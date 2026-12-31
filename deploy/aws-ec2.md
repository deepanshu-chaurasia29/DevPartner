# Deploy DevPartner on one Amazon EC2 server

*31 December 2026 · Mumbai (ap-south-1) · Small pilot · No AWS resources have been created.*

**Prefer Docker for every service?** Follow [the Docker Compose option](docker-ec2.md). It shares the first three steps below and replaces the native server installation. Pick one path on a fresh instance.

**Start here for AWS EC2.** Complete steps 1–3 on this page, then continue straight through [steps 4–9 in the shared Ubuntu instructions](README.md#4-install-the-server-software). Skip the Oracle and Lightsail instructions. This plan uses an existing domain, one public IPv4 and one Ubuntu machine. Visitors open your HTTPS link in their browser. Your laptop can be off.

```text
                       One EC2 instance in Mumbai
                  ┌──────────────────────────────────────────┐
Browsers ─ HTTPS ─┤ Nginx ─────── React files                │
         └ WSS ───┤       └────── Spring Boot ── PostgreSQL  │
                  │               127.0.0.1:8090   :5432     │
         ┌ TURN ──┤ coturn in Docker, using the host network │
                  └──────────────────────────────────────────┘

Delhi browser  ←──── WebRTC voice directly when possible ────→  Patna browser
               └──── via coturn when a relay is needed ──────┘
```

Spring Boot uses STOMP to send the ring and answer. [VoiceCallService](../backend/src/main/java/dev/devpartner/service/VoiceCallService.java) checks the accepted connection and keeps active calls in memory. Use one running API instance. [VoiceIceService](../backend/src/main/java/dev/devpartner/service/VoiceIceService.java) requires TURN configuration for public calls and issues temporary credentials to the participants. Database records live on the EC2 disk. If this one machine goes down, all three services go down together.

## What will it cost?

**Choose one t4g.small with Ubuntu 24.04 Arm64 for a small pilot.** It has 2 vCPUs and 2 GiB of memory. Build on your PC and watch memory on EC2. The [pinned coturn image](https://hub.docker.com/r/coturn/coturn/tags?name=4.19.2-r0) includes Linux Arm64, and [PostgreSQL's Ubuntu repository](https://www.postgresql.org/download/linux/ubuntu/) supports Arm64 on LTS releases. The website is static and the Spring Boot JAR runs on the server's Java 21 runtime. We have not load-tested this instance.

[Amazon's T4g offer](https://aws.amazon.com/ec2/instance-types/t4/) and [EC2 FAQ](https://aws.amazon.com/ec2/faqs/) list **750 free t4g.small instance hours per month through 31 December 2027**, including Mumbai. The allowance is shared across regions. One instance running 24/7 fits even in a 31-day month (744 hours). It covers compute only. Check for the $0 instance usage line under **Billing → Bills → EC2** once usage appears. Budget for the regular price if the trial is unavailable, already used or expired.

| Item for an average 730-hour month | During T4g trial | Regular t4g.small | Regular t4g.medium |
| --- | ---: | ---: | ---: |
| Linux On-Demand compute | $0 | $0.0112/h × 730 = $8.18 | $0.0224/h × 730 = $16.35 |
| 30 GB encrypted gp3 disk at $0.0912/GB-month, baseline performance | $2.74 | $2.74 | $2.74 |
| One public IPv4 at $0.005/hour | $3.65 | $3.65 | $3.65 |
| PostgreSQL, Nginx, Let's Encrypt and coturn on this machine | $0 extra | $0 extra | $0 extra |
| **Monthly total before account credits and taxes** | **$6.39** | **$14.56** | **$22.74** |
| Example full bill at ₹90 per USD with 18% GST | ~₹678 | ~₹1,546 | ~₹2,415 |

Totals use unrounded rates. The 4 GiB `t4g.medium` is a possible Paid plan upgrade if memory runs low. It does not get the small instance's free hours. For an x86-only deployment, `t3.small` with the x86_64 Ubuntu image costs about $22.74/month at $0.0224/hour plus the same disk and IP.

Rates come from the [AWS Mumbai EC2 and EBS price list, large CSV](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AmazonEC2/current/ap-south-1/index.csv) published 29 December 2026 and [AWS public IPv4 pricing](https://aws.amazon.com/vpc/pricing/). The rupee example uses an illustrative exchange rate and assumes [standard AWS India GST](https://aws.amazon.com/tax-help/india/) on the full bill after credits run out. Your invoice depends on hours, rates, taxes and credits. Recheck [AWS Pricing Calculator](https://calculator.aws/) before launching. Allow separately for the domain, paid DNS if used, backups, extra storage and excess traffic. This design needs no RDS, NAT Gateway, load balancer or paid calling API.

**Can I start free?** Yes, if your account qualifies. For new customers under the [AWS plan rules](https://docs.aws.amazon.com/awsaccountbilling/latest/aboutv2/free-tier-plans.html), AWS gives $100 at sign-up and offers up to $100 more for completing eligible activities. The [EC2 eligibility list](https://docs.aws.amazon.com/AWSEC2/latest/UserGuide/ec2-free-tier-usage.html) includes t4g.small and gp3. Check the AMI and instance labels in your own console. Usage consumes credits.

- **Six months of the pilot** cost about **$38.32** under the T4g trial or **$87.37** at full t4g.small rates. Both fit within $100 if all charges are eligible, the balance is untouched and traffic stays in the included allowance. Other services consume the same credits.
- The T4g offer and account plan have separate deadlines. The Free plan ends after **six months or when credits run out**, whichever happens first. AWS then closes the Free plan account and access stops. Back up and upgrade to Paid **before** this deadline to keep the site available. Unused eligible credits can continue on Paid up to 12 months from initial sign-up. Paid usage beyond credits is billable. An existing account should check the remaining balance and expiry before choosing a plan.
- [AWS includes 100 GB/month of outbound internet transfer](https://aws.amazon.com/about-aws/global-infrastructure/global-network/faqs/) shared across eligible services and regions. Website traffic counts too. A direct call sends audio between the two browsers. When TURN relays a call, the server sends an audio stream to each person. For example, if total eligible outbound traffic is 150 GB, the extra 50 GB in Mumbai costs about **$5.47** at the [first paid rate of $0.1093/GB](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AWSDataTransfer/current/ap-south-1/index.csv), before tax. Actual usage varies with call duration, audio bitrate and how often the relay is used.

## 1. Create the AWS account and launch a server

1. Go to [AWS Free Tier](https://aws.amazon.com/free/). Create an account or sign in. If eligible, choose the **Free plan** for the pilot. Complete email, phone, payment and [India customer verification](https://docs.aws.amazon.com/in_en/accounts/latest/reference/manage-accounts-india-in-aws-settings.html) as prompted. Enable [multi-factor authentication](https://docs.aws.amazon.com/IAM/latest/UserGuide/best-practices.html) and use an appropriate administrator sign-in for setup. No AWS access keys belong in DevPartner.
2. Under **Billing → Credits / Free Tier**, check the remaining balance and expiration. Set credit reminders. Under **Billing and Cost Management → Budgets**, create a [monthly cost budget](https://docs.aws.amazon.com/cost-management/latest/userguide/budgets-create.html) of $15 for the small pilot with email alerts at 50%, 80% and 100%. Exclude credits from the budget's cost calculation to track underlying usage. Alerts can arrive late and do not stop spending. Track the actual credit balance separately.
3. Select **Asia Pacific (Mumbai)** in the region menu. Open [EC2 → Instances → Launch instances](https://docs.aws.amazon.com/AWSEC2/latest/UserGuide/EC2_GetStarted.html). Name it `devpartner-pilot`. Choose **Ubuntu Server 24.04 LTS**, published by Canonical, **64-bit Arm (Arm64)**, standard image without Pro or a Marketplace surcharge. Check for the Free Tier label. The x86_64 image cannot boot on T4g.
4. Choose **t4g.small**, On-Demand, **one** instance. Under Advanced details choose [CPU credit specification → Standard](https://docs.aws.amazon.com/AWSEC2/latest/UserGuide/burstable-performance-instances-how-to.html) to avoid surplus CPU charges. With Standard, sustained load may slow the server after CPU credits run out. Require IMDSv2 for instance metadata. Leave the IAM role empty for this setup.
5. Create an **RSA** key pair named `devpartner` in **.pem** format. Store it privately, for example at `C:\keys\devpartner.pem`. Keep it outside the repository. Under storage choose **30 GB gp3**, encryption with the default EBS key, default IOPS and throughput. Check the volume's **Delete on termination** setting. Make a separate backup before any termination.
6. Expand **Network settings → Edit**. Use the default VPC and a [public subnet](https://docs.aws.amazon.com/vpc/latest/userguide/VPC_Internet_Gateway.html) whose route table has `0.0.0.0/0 → igw-…`. Enable auto-assign public IPv4. Create a security group called `devpartner-public`. Set the rules below before launch or add the custom rules immediately afterwards.

## 2. Enable HTTPS and voice traffic

In **EC2 → Security Groups → devpartner-public → Edit inbound rules**, use one row per protocol and port or range. [Security groups](https://docs.aws.amazon.com/AWSEC2/latest/UserGuide/security-group-rules-reference.html) allow only the incoming traffic you specify.

| Type | Port | IPv4 source | Purpose |
| --- | --- | --- | --- |
| SSH, TCP | 22 | My IP, your current public IP /32 | Administration only |
| HTTP, TCP | 80 | 0.0.0.0/0 | Certificate validation and HTTPS redirect |
| HTTPS, TCP | 443 | My IP initially, then 0.0.0.0/0 after step 8 | Website, OAuth, API and secure WebSocket |
| Custom UDP | 3478 | 0.0.0.0/0 | STUN and TURN |
| Custom TCP | 3478 | 0.0.0.0/0 | TURN over TCP |
| Custom TCP | 5349 | 0.0.0.0/0 | TURN over TLS |
| Custom UDP | 49152–49251 | 0.0.0.0/0 | Relay ports from [turnserver.conf.example](turn/turnserver.conf.example) |

Keep **5432, 8090 and 5173 closed**. Leave normal outbound access enabled, including UDP. If an Ubuntu firewall is active, allow the same ports there. Keep SSH restricted to your own IP. If your ISP changes your IP, update the SSH rule.

1. Launch the instance. Wait for the instance status checks to pass. Open **EC2 → Elastic IPs → Allocate Elastic IP address**. Use Amazon's pool. Select the address, then **Actions → Associate Elastic IP address → Instance → devpartner-pilot**. An [Elastic IP](https://docs.aws.amazon.com/AWSEC2/latest/UserGuide/elastic-ip-addresses-eip.html) replaces the automatic public IPv4 and stays fixed across stops. Use only one public address. AWS bills allocated idle addresses too.
2. If your plan prevents allocation, use the automatic public IPv4 for the pilot. After a stop and start, check whether it changed. Update DNS and coturn's `external-ip` and recreate the relay before testing again.
3. Write down the **public IPv4** and **private IPv4** from the EC2 instance details. The private IP is what Ubuntu sees on its network interface. The AWS internet gateway maps it to the public address. You will need both in step 7.
4. At your DNS provider, create an **A** record named `app` pointing to the public IPv4. Use DNS-only mode. Omit an AAAA record for this IPv4 setup. Replace `app.example.com` with your real hostname everywhere. One hostname works for the website and TURN because the ports differ. Use a domain you control for OAuth.
5. From Windows PowerShell, check the result and connect. Confirm the IP matches the console, then verify the SSH fingerprint against the instance's system log before trusting it.

```powershell
$key = "C:\keys\devpartner.pem"
$target = "ubuntu@app.example.com"
Resolve-DnsName app.example.com -Type A
ssh -i $key $target
```

In the Ubuntu terminal check `uname -m` (expect `aarch64` for T4g), `ip -4 address show scope global`, `sudo ufw status` and `df -h /`. Note the main interface's private IP. Run `exit` to return to PowerShell.

## 3. Build on Windows and upload only the release

Use Java 21, Maven 3.9 and Node 24 on your PC. Start in a new PowerShell window without existing database environment variables. A fresh local build folder keeps the running Windows JAR and local `.env` separate. Reuse the window from step 2 if it meets these conditions, or set `$key` and `$target` again. Stop at any error.

```powershell
Set-Location C:\Programming\PROJECTS\DevPartner
$release = Join-Path $env:TEMP ("devpartner-" + [guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path "$release\frontend","$release\backend" | Out-Null
Copy-Item -Recurse -Path frontend\src,frontend\public,frontend\test,frontend\index.html,frontend\package.json,frontend\package-lock.json,frontend\*.js,frontend\*.mjs -Destination "$release\frontend"
Copy-Item -Recurse -Path backend\src,backend\pom.xml,backend\db -Destination "$release\backend"
Push-Location "$release\frontend"
npm.cmd ci
npm.cmd test
npm.cmd run build
Pop-Location
```

For the backend, use an **isolated local test database**. The example uses your local PostgreSQL 18 installation with a local role that can create databases. PowerShell prompts for the local password. It is never uploaded. This leaves a new test database on your PC. Running the tests against the live EC2 database could create test records there.

```powershell
$pg = "C:\Program Files\PostgreSQL\18\bin"
$testDb = "devpartner_test_" + [guid]::NewGuid().ToString("N").Substring(0,8)
$localUser = "postgres"
$localPass = Read-Host "Password for the local test database role" -AsSecureString
$localCred = [pscredential]::new($localUser, $localPass)
Push-Location "$release\backend"
try {
    $env:PGPASSWORD = $localCred.GetNetworkCredential().Password
    & "$pg\createdb.exe" -h 127.0.0.1 -U $localUser $testDb
    if ($LASTEXITCODE) { throw "Test database creation failed" }
    & "$pg\psql.exe" -h 127.0.0.1 -U $localUser -d $testDb -v ON_ERROR_STOP=1 -f db\init.sql
    if ($LASTEXITCODE) { throw "Test schema creation failed" }
    $env:DB_URL = "jdbc:postgresql://127.0.0.1:5432/$testDb"
    $env:DB_USER = $localUser
    $env:DB_PASSWORD = $env:PGPASSWORD
    mvn.cmd -B clean package
    if ($LASTEXITCODE) { throw "Backend tests or build failed" }
} finally {
    Remove-Item Env:PGPASSWORD,Env:DB_PASSWORD,Env:DB_URL,Env:DB_USER -ErrorAction SilentlyContinue
    Remove-Variable localPass,localCred -ErrorAction SilentlyContinue
    Pop-Location
}
```

Confirm Maven reports `BUILD SUCCESS` and the frontend build has produced `dist`. Then upload these files to the **new** Ubuntu account.

```powershell
scp -i $key -r "$release\frontend\dist" "$release\backend\db" "$($target):~/"
scp -i $key "$release\backend\target\devpartner-api-0.1.0.jar" deploy\turn\compose.yaml deploy\turn\turnserver.conf.example "$($target):~/"
ssh -i $key $target
```

In Ubuntu, check `ls -l ~/dist/index.html ~/db/init.sql ~/db/migrations/V10__network.sql ~/devpartner-api-0.1.0.jar ~/compose.yaml ~/turnserver.conf.example`. Keep the SSH key, database backups, local OAuth secrets and `.env` out of the web directory. Only the built React files go under `/var/www/devpartner`.

## 4–9. Finish on Ubuntu

**[Open step 4 of the Ubuntu guide](README.md#4-install-the-server-software) and follow it through step 9.** The commands there use the files you just uploaded. Keep the following checklist handy.

| Step | What to do | How to check |
| --- | --- | --- |
| [4. Install](README.md#4-install-the-server-software) | Install Java 21, PostgreSQL 18, Docker Compose, Nginx and Certbot. Create the `devpartner` database owned by `devpartner_app` with a fresh password. | `pg_lsclusters` shows PostgreSQL 18 online at port 5432. |
| [5. HTTPS](README.md#5-put-nginx-in-front-of-react-and-spring-boot) | Use the Nginx block and request the Let's Encrypt certificate. | From your allowed IP, `https://app.example.com` serves the site. A backend error is expected until step 8. |
| [6. Sign-in](README.md#6-give-google-and-github-the-public-callback-urls) | Create production OAuth clients. Rotate any credentials previously shared in screenshots. Enter `https://app.example.com/login/oauth2/code/google` and `https://app.example.com/login/oauth2/code/github` at the respective providers. | Both callbacks use HTTPS, the exact domain and no development port. |
| [7. TURN](README.md#7-run-coturn-on-the-same-machine) | Use the private address for `listening-ip` and `relay-ip`. Set `external-ip=PUBLIC_IP/PRIVATE_IP`. Use the same DNS name for the realm and TLS certificate. Apply the Compose override and renewal hook. | `docker compose ps` with the two files shows coturn running. Check the TLS command below. |
| [8. Backend and data](README.md#8-configure-spring-boot-and-choose-a-database-path) | Set `APP_ORIGIN=https://app.example.com` without a trailing slash. Match `TURN_SHARED_SECRET` to `static-auth-secret`. Keep `VOICE_RELAY_ONLY=true` for the test. Choose exactly one data path below. Start the systemd service. | `/api/session` returns HTTP 200 with the expected providers. Open TCP 443 to everyone in the EC2 security group and test Google and GitHub separately. |
| [9. Prove voice](README.md#9-prove-the-relay-works) | Use two connected accounts, one device on Wi-Fi and one on mobile data. Send a chat message and make a forced relay call. | Each person can hear the other, mute, unmute and hang up. Also try declining. Only then set `VOICE_RELAY_ONLY=false`, restart the API and make a new call. |

**Database decision in step 8.** For a clean pilot, run [init.sql](../backend/db/init.sql) once on the empty database. It loads migrations through [V10](../backend/db/migrations/V10__network.sql). For existing profiles, connections and messages, first test a private backup of the fully migrated local database, then follow the `pg_dump` and `pg_restore` path to an empty database. Skip `init.sql` on the restore path. Confirm you have permission to move the data and check for dummy profiles before going public. Keep `JPA_DDL_AUTO=validate`. Never run both paths on the same database.

**Check TURN over TLS from a machine outside EC2** with OpenSSL installed, such as a laptop with WSL. The hostname must be the one on the certificate.

```bash
openssl s_client -connect app.example.com:5349 -servername app.example.com \
    -verify_hostname app.example.com -verify_return_error -brief </dev/null
```

A successful handshake confirms TLS reachability. To check audio, open `chrome://webrtc-internals` before placing the call in Chrome. During a forced call, look for a selected candidate pair with candidate type `relay` and increasing inbound and outbound audio byte counters while both people talk. Test the real controls and listen in both directions. STOMP ringing by itself only proves signaling. If a particular network blocks every port except 443, it may need a separate TURN address providing TLS on 443. Nginx already occupies 443 on this address.

## Keep the pilot running safely

- Keep EC2 running to avoid a cold start. Check `free -h`, `df -h /`, EC2 CPU credit balance and network traffic. Test mobile load time after idle and measure a real call before inviting more people. A 2 GiB server has limited headroom and no uptime or response-time guarantee.
- Keep PostgreSQL on loopback. Check `sudo ss -lntp | grep -E ':(5432|8090)\b'` for local addresses. Do not expose either service directly to the internet.
- Before using real data, arrange daily encrypted database backups **off the instance** with retention limits. Restore into a separate test database and check profiles and chats. A backup on the same disk is lost with the disk. Review backup storage costs. Install security updates and plan restarts around calls.
- If the instance stops, the site is offline. [EBS storage](https://aws.amazon.com/ebs/pricing/) and allocated public IPv4 can continue costing money. If you retire the pilot, back up first and review retained volumes, snapshots, Elastic IPs and DNS charges under Billing. Releasing a fixed IP requires updating DNS and TURN before reusing the deployment.

**Verification boundary.** The price estimates and configuration were checked against the project and AWS documentation. AWS provisioning, public certificate issuance, production OAuth and a live call between separate networks still need to be verified on the actual server.
