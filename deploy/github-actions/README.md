# Phase 3 · GitHub Actions to Docker Hub to EC2

After one-time setup, a normal push to `main` tests and deploys DevPartner. You can run tests and prepare AWS while the website is offline. Complete the [Phase 2 deployment](../ec2-manual/README.md) before saving the AWS role in GitHub. This workflow builds ARM64 images for an ARM64 EC2 instance.

| Event | What happens |
| --- | --- |
| Pull request targeting `main` | Run the backend and frontend test jobs. |
| Push to `main` before `AWS_ROLE_ARN` exists | Run tests and show the GitHub identity needed for AWS setup. |
| Push to `main` after setup | Test, publish both images and the production Compose file, update EC2 and verify public HTTPS. |
| Push with `AUTO_DEPLOY=false` | Pause automatic releases and keep running tests. |
| Manual run on `main` | Choose `setup` to retrieve the identity again or `release` to explicitly deploy after tests. |

There is no file filter. A documentation-only change on `main` also starts this workflow. When pushes overlap, the server updates one release at a time. A stale run cannot start an update after the branch-head check finds a newer commit.

```text
Pull request → Java + temporary PostgreSQL 18 tests ─┐
             → React build + tests + release checks ─┘
                                ↓ main release only
GitHub Actions → private Docker Hub → backend, frontend, compose.yaml
       │                                    ↓
       └── temporary AWS access → Systems Manager → EC2 pulls one Compose file
                                                       ↓
                                        Compose updates api and web
                                        PostgreSQL and TURN keep running
```

The [workflow](../../.github/workflows/ci-cd.yml) uses [one Compose template](../../docker-compose.prod.yml) for all four services. Dockerfiles build the images in CI. EC2 downloads the release file and Compose pulls the two application images it names. Docker can reuse existing layers. The deployment keeps the PostgreSQL volume, TURN, Nginx settings, database passwords, OAuth credentials and TLS certificates on the server.

[Docker Compose publish](https://docs.docker.com/compose/how-tos/oci-artifact/#limitations) excludes bind mounts. DevPartner mounts files from EC2, so we use [ORAS with Docker Hub](https://docs.docker.com/docker-hub/repos/manage/hub-images/oci-artifacts/) to store one YAML file as an OCI artifact. An artifact is a versioned file in the registry. Only the two image names change. The host checks the file against its approved template before running it. New mounts, ports or service definitions require an administrator to review and update that template separately.

## 1. Put the workflow and the application in GitHub

**GitHub** · Open [DevPartner → Settings → Secrets and variables → Actions](https://github.com/deepanshu-chaurasia29/DevPartner/settings/secrets/actions). If you already configured `AWS_ROLE_ARN`, this first push can deploy. Set `AUTO_DEPLOY` to `false` temporarily if the server still needs preparation. For a new setup, leave `AWS_ROLE_ARN` unset through section 5. Check **Settings → Actions → General** and allow the workflow to run. Limit who can change `main` and review changes to workflows and Dockerfiles.

**Windows PowerShell** · Open the DevPartner folder. The workflow lives under `.github/workflows` at the repository root. The two Compose files are at the root. Shared scripts and server settings live under `deploy/`.

```powershell
Set-Location C:\Programming\PROJECTS\DevPartner
git status --short
git status --short --untracked-files=all -- deploy
git diff --cached --stat
```

Review the working tree and anything already staged. Check the server templates for private files. The first commit after reorganizing needs the current Dockerfiles, moved source files, tests, release scripts and guides. If these are the intended changes, stage them together.

```powershell
git add -- .github/workflows/ci-cd.yml deploy/github-actions deploy/.gitattributes
git add -- .gitignore .gitattributes docker-compose.yml docker-compose.prod.yml .env.example frontend/nginx.conf
git add -- backend/.dockerignore backend/Dockerfile backend/pom.xml backend/db backend/src
git add -- frontend/.dockerignore frontend/Dockerfile frontend/src frontend/test frontend/public
git add -- frontend/index.html frontend/package.json frontend/package-lock.json frontend/vite.config.js frontend/exportSkills.mjs frontend/skillAssets.js
git add -- README.md ARCHITECTURE.md AGENTS.md deploy/README.md deploy/aws-ec2.md deploy/docker-ec2.md
git add -- deploy/local/README.md deploy/ec2-manual deploy/docker deploy/turn
git diff --cached --name-status
git ls-files -- discussions .env backend/.env
git diff --cached --check
```

The `git ls-files` command should print nothing. A staged `D` for the previously tracked journal removes it from the next snapshot and keeps the local copy. Old commits still contain the old file. Inspect `git diff --cached` locally. Stop for unintended changes, private keys, real credentials, backups or personal data. Use only blank examples for settings. Rotate any previously shared secrets before going public.

When ready, publish the reviewed commit. If the repository requires pull requests, push a feature branch and merge it after the tests pass.

```powershell
git commit -m "Test DevPartner and publish versioned Compose releases to EC2"
git push origin main
```

Open [Actions → DevPartner CI/CD](https://github.com/deepanshu-chaurasia29/DevPartner/actions/workflows/ci-cd.yml). On a new setup, expect two test jobs, **Show the AWS trust value** and skipped release jobs. The warning about the missing role is expected at this stage. The test database is created and discarded on the runner. The real application passwords and OAuth secrets are unnecessary for these tests.

## 2. Get the GitHub identity for AWS

Open the first push run's **Summary**. Copy the entire `GitHubSubject` value. It ends with `:ref:refs/heads/main`. Check that the owner and repository are yours. GitHub can include numeric IDs in this value. Use it exactly as displayed.

If you need another copy, choose **Actions → DevPartner CI/CD → Run workflow**, select `main` and `setup`, then click **Run workflow**. [Manual runs](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/manually-run-a-workflow) become available once the workflow is on the default branch.

This step reads only the subject of a short-lived [GitHub OIDC identity](https://docs.github.com/en/actions/how-tos/secure-your-work/security-harden-deployments/oidc-in-aws). The workflow prints no token. The setup option never publishes images or deploys.

## 3. Prepare the existing EC2 instance for Systems Manager

**AWS console** · Select the region containing DevPartner, for example Mumbai (`ap-south-1`). Open **EC2 → Instances → DevPartner** and copy the instance ID beginning with `i-`.

1. Under **Security**, open the instance's IAM role. If it already has Systems Manager access and the node shows Online, keep it. Otherwise use **IAM → Roles → existing EC2 role → Add permissions → Attach policies** and add `AmazonSSMManagedInstanceCore`. Check whether the role is shared before changing it.
2. If the instance has no role, create an IAM role for **AWS service → EC2**, attach `AmazonSSMManagedInstanceCore` and name it `DevPartnerInstanceSSM`. In **EC2 → Instances → select the instance → Actions → Security → Modify IAM role**, attach it. Preserve any existing instance permissions.
3. Keep SSH port 22 restricted to your own IP. SSM Agent needs outbound HTTPS to AWS. GitHub runners never SSH to EC2.

**Ubuntu SSH terminal** · Check the SSM Agent. The command document uses environment interpolation, which needs agent 3.3.2746.0 or later.

```bash
snap list amazon-ssm-agent
sudo systemctl is-active snap.amazon-ssm-agent.amazon-ssm-agent.service
```

For an existing Ubuntu Snap installation, run `sudo snap refresh amazon-ssm-agent` if outdated and `sudo snap start amazon-ssm-agent` if stopped. If the Snap is absent, check for an existing Debian agent before following the [Ubuntu installation instructions](https://docs.aws.amazon.com/systems-manager/latest/userguide/agent-install-ubuntu-64-snap.html). Use one installation. Confirm **AWS Systems Manager → Fleet Manager → Managed nodes** shows your instance as **Online**. See [instance permissions](https://docs.aws.amazon.com/systems-manager/latest/userguide/setup-instance-permissions.html).

## 4. Give GitHub limited deployment access

**AWS console** · In **IAM → Identity providers**, look for `token.actions.githubusercontent.com`. If present, verify the audience includes `sts.amazonaws.com`. Otherwise choose **Add provider → OpenID Connect**. Enter `https://token.actions.githubusercontent.com` as the URL and `sts.amazonaws.com` as the audience. Add the provider once per AWS account.

1. Open **CloudFormation** in the EC2 region. Choose **Create stack → With new resources → Choose an existing template → Upload a template file**.
2. Select `C:\Programming\PROJECTS\DevPartner\deploy\github-actions\aws.yaml`.
3. Use stack name `DevPartnerDelivery`. Select the existing EC2 instance under `InstanceId`. Paste the exact `GitHubSubject` from step 2.
4. Review [the template](aws.yaml), acknowledge IAM resource creation and submit. Wait for `CREATE_COMPLETE`. Open **Outputs** and save `RoleArn`, `Region` and `Target` for step 6.

This second role belongs to GitHub. Leave the EC2 instance role in place. The workflow can send only the `DevPartnerRelease` command to the chosen instance. It can read invocation results within that region because [GetCommandInvocation](https://docs.aws.amazon.com/service-authorization/latest/reference/list_ssm.html) has no resource-level filter. Keep secrets out of SSM output. No AWS access keys or EC2 PEM file go into GitHub.

## 5. Prepare the server once

**Docker Hub** · Keep the private `maideepanshu/devpartner` repository. Use three separate [access tokens](https://docs.docker.com/security/access-tokens/personal-access-tokens/) with expiry dates. Reuse the EC2 read-only token from Phase 2 if valid. Save them privately.

| Token | Access | Where to use it |
|---|---|---|
| `devpartner-ec2-pull` | Repo Read-only | Ubuntu Docker login |
| `devpartner-actions-push` | Repo Read & Write | GitHub secret `DOCKERHUB_TOKEN` |
| `devpartner-actions-cleanup` | [Tag Admin](https://docs.docker.com/security/access-tokens/reference/) if available, otherwise Repo Read, Write, Delete | GitHub secret `DOCKERHUB_CLEANUP_TOKEN` |

Use a repository-scoped credential if available. The broad delete permission can affect other repositories under the same account. Keep it off the EC2 instance. Set the cleanup secret only after reviewing the policy below. Without it the workflow records verified releases and skips Docker Hub deletion.

**Windows PowerShell** · Use the current EC2 public IPv4 from the AWS console. The existing SSH key stays on your computer.

```powershell
Set-Location C:\Programming\PROJECTS\DevPartner
$ip = Read-Host 'EC2 public IPv4'
$key = 'C:\keys\devpartner.pem'
scp -i $key .\deploy\github-actions\release.sh .\deploy\github-actions\install-oras.sh "ubuntu@${ip}:"
ssh -i $key "ubuntu@${ip}"
```

**Ubuntu SSH terminal** · Review the two scripts before installing them. The [installer](install-oras.sh) checks the [ORAS ARM64 release checksum](https://github.com/oras-project/oras/releases/expanded_assets/v1.5.0). The [release script](release.sh) is owned by root.

```bash
cd ~
sed -i 's/\r$//' release.sh install-oras.sh
sudo apt-get update
sudo apt-get install -y jq curl util-linux
bash install-oras.sh
sudo install -o root -g root -m 0700 release.sh /usr/local/sbin/devpartner-release
sudo -H docker login --username maideepanshu
```

Enter the **read-only token** at the password prompt. This replaces Phase 2's temporary registry login. Keep the root login available for unattended pulls. ORAS [reuses Docker credentials](https://oras.land/docs/how_to_guides/authentication/). Use a credential helper where available. Without one, Docker stores reversible credentials under `/root/.docker/config.json`. Restrict that file to root. Renew the token before expiry.

```bash
cd /opt/devpartner-live
sudo docker compose -f compose.yaml config --quiet
sudo docker compose -f compose.yaml ps
sudo grep -E '^(HUB_USER|VERSION)=' .env
sudo curl -fsS --resolve mydevpartner.online:443:127.0.0.1 https://mydevpartner.online/api/session |
  jq -e '.providers.google == true and .providers.github == true and .user == null'
```

Expect all four services running and `true`. The phase 2 `.env` should contain plain `HUB_USER=maideepanshu` and `VERSION=1.0` or your actual current tag suffix. Keep both current application images on disk for recovery. Preserve the original `compose.yaml`, `api.env`, `db.env`, `site/`, `tls/`, `acme/`, `schema/` and `turnserver.conf`. The template comparison also checks comments and spacing. Review any differences before reconciling a customized server template.

## 6. Add GitHub settings

**GitHub → DevPartner → Settings → Secrets and variables → Actions**. Use **New repository secret** for each token. Use **New repository variable** for the rest.

| Type | Name | Value |
|---|---|---|
| Secret | `DOCKERHUB_TOKEN` | Docker Hub read and write token |
| Optional secret | `DOCKERHUB_CLEANUP_TOKEN` | Separate Docker Hub tag deletion token for the five-release retention policy |
| Variable | `DOCKERHUB_USERNAME` | `maideepanshu` or your actual Docker Hub namespace |
| Variable | `AWS_REGION` | CloudFormation output `Region` |
| Variable | `EC2_INSTANCE_ID` | CloudFormation output `Target` |
| Optional variable | `AUTO_DEPLOY` | Leave unset for automatic releases. Set `false` only to pause automatic releases. |
| Variable | `AWS_ROLE_ARN` | CloudFormation output `RoleArn`. Save this last, after checking HTTPS in section 7. |

## 7. Activate deployment on push

**Windows PowerShell** · Check the public route first. The last reported timeout on port 443 still needs confirmation. Confirm both login providers are enabled.

```powershell
$session = Invoke-RestMethod -Uri 'https://mydevpartner.online/api/session' -TimeoutSec 15 -ErrorAction Stop
$session.providers
```

Expect `google` and `github` both set to `True`. If it times out, check the instance IP, DNS and the saved [HTTPS inbound rule](https://docs.aws.amazon.com/AWSEC2/latest/UserGuide/security-group-rules-reference.html) for public TCP 443. Check the server's HTTPS listener too. Keep the database and backend ports private.

**GitHub** · Back up PostgreSQL and choose a quiet time. Replacing containers can interrupt sign-ins and active calls. Save `AWS_ROLE_ARN` and clear any old `AUTO_DEPLOY=false` override or set it to `true`. Changing a variable alone does not trigger a run. Push your next reviewed commit to `main` as usual. If you want to deploy the existing commit immediately, choose **Actions → DevPartner CI/CD → Run workflow → main → release** once. Follow the tests, publish and deployment jobs in Actions.

Each release uses `<commit>-<run-id>-<attempt>`. Docker Hub receives `backend-<version>` and `frontend-<version>`, then `compose-<version>`. EC2 downloads that last file, verifies it, pulls both application images and starts them together. It checks the homepage and anonymous session for up to two minutes and saves the new `VERSION` only after success. GitHub then checks the public website.

Try both logins, a connection, chat and a two-network voice call. If a required setting is missing, the publish job reports the names before building either image. Fix the settings and rerun the latest commit. Setting `AUTO_DEPLOY=false` pauses future push releases. An explicit manual release remains available.

## How EC2 keeps disk usage under control

The release script keeps two working versions of the API and frontend on EC2. If A, B and C succeed in order, C stays active and B remains available for rollback. The script removes A's local CI tags after C passes the local HTTPS checks. The public check runs separately from GitHub. If C fails on the server, the script skips cleanup and preserves A and B. A later successful deployment can also clear leftover tags from failed attempts.

Only `backend-<commit>-<run-id>-<attempt>` and `frontend-<commit>-<run-id>-<attempt>` in the configured DevPartner repository qualify. Manual tags such as `1.0`, tags used by containers, other repositories and volumes stay untouched. Docker [shares image layers](https://docs.docker.com/reference/cli/docker/image/pull/) across tags, so freed space varies. [Removing a local tag](https://docs.docker.com/reference/cli/docker/image/rm/) leaves Docker Hub unchanged. A failed cleanup logs a warning and the healthy release keeps running.

Allow space for the incoming pair before the switch. PostgreSQL data, logs and backups need their own capacity planning. To review disk usage on Ubuntu, run `df -h /` and `sudo docker system df -v`. No scheduled prune job is needed.

If you installed an older script in step 5, copy just `release.sh` again using the same PowerShell window and SSH settings.

```powershell
scp -i $key .\deploy\github-actions\release.sh "ubuntu@${ip}:"
```

In the Ubuntu SSH terminal, install the reviewed script between deployments.

```bash
sed -i 's/\r$//' ~/release.sh
bash -n ~/release.sh && sudo install -o root -g root -m 0700 ~/release.sh /usr/local/sbin/devpartner-release
```

The next successful release applies the policy. Installing the script alone does not delete images or restart containers.

## How Docker Hub keeps five successful releases

The [cleanup script](hub-retention.mjs) runs under the same deployment lock after GitHub verifies public HTTPS and both provider flags. It adds a timestamped `success-` tag to the Compose artifact using [ORAS](https://oras.land/docs/commands/oras_tag/). This records the deployment order, even when images were built in a different order. The marker points to the existing file.

When the sixth verified release succeeds, GitHub removes the oldest verified release's backend, frontend, Compose and success tags. Five releases normally have 20 tags. A rerun of the same version counts once. The script calls the [Docker Hub single-tag endpoint](https://github.com/docker/hub-tool/blob/main/pkg/hub/tags.go). It leaves manual tags, failed uploads and releases without a success marker untouched, including versions published before this policy. Review these separately if storage continues to grow.

Missing tags in a protected release stop deletion. If removal fails halfway through, the old marker stays for a later retry. Check the Actions retention step for warnings, token expiry or [immutable tag restrictions](https://docs.docker.com/docker-hub/repos/manage/hub-images/manage/). A maintenance failure leaves the verified deployment running. Removing `DOCKERHUB_CLEANUP_TOKEN` pauses future remote deletions. Save any historical release you need before enabling cleanup.

## If a release fails

- **Tests or publish failed** · EC2 was not asked to switch. Fix the first failing step and retry.
- **SSM command failed or timed out** · Open **Systems Manager → Run Command → Command history** and find the ID in Actions. Confirm the actual result before retrying. The GitHub job can end while the server command continues.
- **Image pull or template comparison failed** · The existing pair stays up. Verify the read-only login, repository name, disk space and matching templates.
- **Container start or local health check failed** · The script attempts to restore the old pair from disk. Look for `Previous version restored`. If only the external check fails, the server keeps the locally healthy version. Inspect DNS, HTTPS and network access.
- **Manual recovery** · Pause automatic deployment and wait for any active release to finish. In `/opt/devpartner-live`, inspect `sudo cat .previous-version` and `sudo docker compose ps -a`. Confirm the version you want in the Actions history. For a compatible rollback, use `sudo nano .env` to set only `VERSION` to the last working suffix. Run `sudo docker compose -f compose.yaml up -d --no-deps --pull never api web`. If the old images are missing, run `sudo -H docker compose -f compose.yaml pull api web` first. Recheck HTTPS and both logins.

This pipeline updates the application on an existing host. A fresh host still needs Phase 2 database initialization, OAuth, TLS and TURN configuration. Apply reviewed database migrations separately with a tested backup. Never remove the PostgreSQL volume during a release. Monitor EC2 disk usage and retain a known working pair of images.
