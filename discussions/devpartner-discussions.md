# DevPartner discussions

## 1. How the backend packages work together

*Added 29 December 2026, 2:07 AM IST · Updated 29 December 2026, 2:24 AM IST*

Imagine you open DevPartner for the first time. You sign in with GitHub, add `Java`, `SpringBoot` and `C++`, then click **View my profile**. The next time you sign in, your skills are already there.

How did those three tags travel from your browser to PostgreSQL and back?

### 1. Where does everything start?

DevPartner has two parts. The `frontend` uses React to show the screens. The `backend` uses Spring Boot to handle login, check skills and save profiles.

When you run [DevPartnerApi.java](../backend/src/main/java/dev/devpartner/DevPartnerApi.java), Spring starts its **IoC container**. It finds classes such as `ProfileController` and `ProfileService`, creates their objects and connects them. Spring calls these objects **beans**.

**Where are IoC and Dependency Injection in our code?**

Open the constructor in [ProfileService.java](../backend/src/main/java/dev/devpartner/service/ProfileService.java). It asks for `ProfileDao`, `SkillPolicy` and `ConnectionRequestRepository`.

- **Inversion of Control (IoC)** means Spring manages these objects for us.
- **Dependency Injection (DI)** is how Spring supplies them to the constructor.

Why is there no `@Autowired`? The class has one constructor, so Spring uses it automatically.

### 2. You click Continue with GitHub

**`config` — Define the access rules.** [SecurityConfig](../backend/src/main/java/dev/devpartner/config/SecurityConfig.java) lets anyone start the login process. Saving skills requires a signed-in session.

**`security` — Identify the user.** After GitHub confirms your login, Spring Security calls [OAuthLoginSuccessHandler](../backend/src/main/java/dev/devpartner/security/OAuthLoginSuccessHandler.java). It uses [OAuthIdentityMapper](../backend/src/main/java/dev/devpartner/security/OAuthIdentityMapper.java) to read your account details.

Why do we need a mapper? GitHub calls your profile picture `avatar_url`. Google calls it `picture`. The mapper puts either value into the same field in `AccountIdentity`. Now `ProfileService.signIn()` can handle both providers the same way.

### 3. How does DevPartner know whether you're a new user?

```text
ProfileService.signIn()
          ↓
ProfileDao.saveIdentity()
          ↓
ProfileRepository.findByAccountId()
          ├── First login  → Create a profile with an empty skill list
          └── Return visit → Refresh account details and keep saved skills
```

**What's the difference between DAO and Repository?**

- **`repo` — Provide database operations.** [ProfileRepository](../backend/src/main/java/dev/devpartner/repo/ProfileRepository.java) declares methods like `findByAccountId()`. Spring Data JPA creates the implementation for us.
- **`dao` — Decide which operations to use and in what order.** DAO stands for **Data Access Object**. We wrote [ProfileDao.saveIdentity()](../backend/src/main/java/dev/devpartner/dao/ProfileDao.java) to handle the two cases in the diagram.

React then calls `GET /api/session`. An empty skill list tells React to open the skill editor.

### 4. You enter your skills and click View my profile

Pressing **Enter** creates a tag in [SkillEditor.jsx](../frontend/src/SkillEditor.jsx). Clicking **View my profile** sends the full list to `PUT /api/me/skills`.

```json
{ "skills": ["Java", "SpringBoot", "C++"] }
```

**`controller` — Receive the request.** [ProfileController](../backend/src/main/java/dev/devpartner/controller/ProfileController.java) gets your identity from the signed-in session. That's why the request only needs the skill list.

**`dto` — Define what data enters and leaves the application.** DTO stands for **Data Transfer Object**. Spring converts the JSON into [UpdateSkillsRequest](../backend/src/main/java/dev/devpartner/dto/UpdateSkillsRequest.java). The controller passes your identity and skills to the service.

### 5. Who decides whether a skill is valid?

**`service` — Apply the rules.** Here are the two lines inside `ProfileService.updateSkills()`.

```java
var normalized = skills.normalize(input);
return ProfileResponse.from(profiles.replaceSkills(identity, normalized));
```

The first line calls [SkillPolicy](../backend/src/main/java/dev/devpartner/service/SkillPolicy.java). If the backend receives `Java`, `java` and `C++`, it keeps `Java` and `C++` in that order.

The second line asks the DAO to replace the skills and turns the updated profile into a response.

**`exception` — Explain what went wrong.** What if the backend receives `[]` as a skill name? `SkillPolicy` raises `InvalidSkillsException` on the first line. [ApiExceptionHandler](../backend/src/main/java/dev/devpartner/exception/ApiExceptionHandler.java) returns **400 Bad Request** with a reason. The save on the second line never runs.

### 6. How do Java objects become database rows?

**`model` — Represent the data.** [Profile](../backend/src/main/java/dev/devpartner/model/Profile.java) is a JPA entity. One object represents one row in the `profiles` table.

```text
Java object             PostgreSQL row
accountId       →       account_id
displayName     →       display_name
skills[]        →       skills  [Java, SpringBoot, C++]
```

**JPA** defines how to map objects to tables. **Hibernate** implements JPA. It tracks changes to the profile and writes the skill list into one PostgreSQL column.

`@Transactional` keeps the update together. Spring commits the change on success. An unhandled runtime exception rolls it back.

**Why do we need a DTO when we already have a model?** The model includes the internal account ID. [ProfileResponse](../backend/src/main/java/dev/devpartner/dto/ProfileResponse.java) selects the fields React needs to display your profile, including your name, photo and skills.

### 7. Where does AOP fit in?

**`aop` — Run shared code around service methods.** AOP stands for **Aspect-Oriented Programming**. With debug logging enabled, [ServiceTimingAspect](../backend/src/main/java/dev/devpartner/aop/ServiceTimingAspect.java) starts a timer before a service method runs and logs the duration afterwards. We write that timing code once.

### Quick revision — Trace one save

```text
React → ProfileController → ProfileService → SkillPolicy
                                                │
                      ┌─────────────────────────┴───────────────┐
                    Valid                                    Invalid
                      ↓                                         ↓
            ProfileDao → ProfileRepository             ApiExceptionHandler
                      ↓                                         ↓
            Hibernate → PostgreSQL                        HTTP 400
                      ↓
            ProfileResponse → React
```

To see this in IntelliJ, set a breakpoint in `ProfileController.updateSkills()`. Save a skill and step into `ProfileService.updateSkills()`. Watch how `input` becomes `normalized` before the DAO updates your profile.

---

## 2. How Search finds developers who share your skills

*Added 29 December 2026, 2:30 AM IST*

Imagine you want a partner to practise building a Spring Boot project. Your profile has six skills. You open **Discover** and click **Search**. Why does Rahul appear in the results while someone who knows all six of your skills might be missing?

We built Search to help you meet new developers. A match needs **at least five distinct skills in common** with you. An accepted connection already has a place in your Connections list.

### 1. What happens when you click Search?

[DeveloperSearch.jsx](../frontend/src/DeveloperSearch.jsx) calls `searchMatches()` in [api.js](../frontend/src/api.js). React sends `GET /api/me/matches` to Spring Boot.

**How does the backend know whose skills to use?** [ProfileController.findMatches()](../backend/src/main/java/dev/devpartner/controller/ProfileController.java) gets your identity from the signed-in session. [ProfileService.findMatches()](../backend/src/main/java/dev/devpartner/service/ProfileService.java) then uses `ProfileDao` to read your saved skills from PostgreSQL.

### 2. How do we compare two skill lists?

Suppose Rahul saved his skills when DevPartner allowed spaces in names.

| Profile | Skills |
| --- | --- |
| You | Java, SpringBoot, Git, SQL, Docker, React |
| Rahul | java, Spring Boot, GIT, SQL, Docker, Python |

A direct comparison would miss `Java` and `java`. So [SkillPolicy.matchKeys()](../backend/src/main/java/dev/devpartner/service/SkillPolicy.java) converts each skill to lowercase, removes spaces from older entries and skips invalid names. These changes apply during the comparison. Your profile still shows the spelling you saved.

```text
You     → java  springboot  git  sql  docker  react
Rahul   → java  springboot  git  sql  docker  python
Shared  → java  springboot  git  sql  docker         = 5
```

**Why use a Java Set?** A set holds each value once. Even if an older profile contains both `Java` and `JAVA`, they contribute one match. If you have fewer than five distinct valid skills, the service can return an empty list immediately.

### 3. Why might someone with six shared skills be missing?

[ProfileDao.findMatchCandidates()](../backend/src/main/java/dev/devpartner/dao/ProfileDao.java) calls [ProfileRepository.findUnconnectedCandidates()](../backend/src/main/java/dev/devpartner/repo/ProfileRepository.java). The database query excludes your own profile and checks for an accepted request in both directions. Whether you sent the request or received it, an accepted partner is excluded before Java counts the matches.

### 4. Where does the actual counting happen?

This line comes from `SkillPolicy.sharedCount()`.

```java
return (int) matchKeys(otherSkills).stream().filter(ownSkills::contains).count();
```

Read it from left to right. Take Rahul's unique skills, keep each one that also appears in your set, then count what remains. That gives Rahul five matches.

`ProfileService` keeps results with at least `MIN_SHARED_SKILLS` (currently 5) and sorts them by the highest count first. It uses the public developer key to keep tied results in a consistent order.

| Developer | Shared skills | What you see |
| --- | ---: | --- |
| Asha | 6 | First result |
| Rahul | 5 | Second result |
| Neha | 4 | Below the minimum |
| Riya | 6 | Already connected, so the query skips her |

### 5. How do the results get back to the screen?

Each [DeveloperMatch](../backend/src/main/java/dev/devpartner/dto/DeveloperMatch.java) carries a display name, username when available, shared skill count, outgoing request status and a public key. React uses the key for the **Connect** button. If you already sent a request, the row can show **Request sent** or **Request closed**.

### What changed as we built Search?

The first version displayed a provider account ID. We changed the result to show the developer's name and username. We also made matching ignore capitalization and excluded accepted connections. If you accept a request while older results are open, React hides that developer when the connections list refreshes.

### Quick revision

```text
Discover → Search → GET /api/me/matches
                          ↓
              Read your saved skills
                          ↓
           Exclude you and your connections
                          ↓
              Count unique shared skills
                          ↓
           Keep 5 or more → Sort → Display
```

To follow this in IntelliJ, put a breakpoint in `ProfileService.findMatches()` and click **Search**. Inspect `ownSkills`, then step into `SkillPolicy.sharedCount()` to see which skills count for one developer.

*Discussion history — From this entry onward, keep dated notes on each discussion, including mistakes, changes of approach and corrections, so the project's history stays easy to follow.*
