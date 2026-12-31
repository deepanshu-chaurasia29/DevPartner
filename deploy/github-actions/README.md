# Phase 3 · Automatic deployment to EC2

```text
Push to main → GitHub tests → Docker Hub → EC2 checks every minute → HTTPS verification
```

Start with the existing [Phase 2 ARM64 server](../ec2-manual/README.md). The website, login providers, PostgreSQL and Docker Compose must already work. The server must be reachable over SSH from your laptop. Keep the SSH key on the laptop. You can skip the old Identity Provider, CloudFormation and Systems Manager steps.

## 1. Save one GitHub secret

In [Docker Hub](https://app.docker.com/settings/personal-access-tokens), use a **Read & Write** token for GitHub and keep your Phase 2 **Read-only** token for EC2. Store them privately.

In [GitHub Actions secrets](https://github.com/deepanshu-chaurasia29/DevPartner/settings/secrets/actions), choose **New repository secret**. Set `DOCKERHUB_TOKEN` to the Read & Write token. The default Docker Hub repository is `maideepanshu/devpartner`. If your Phase 2 namespace differs, set the repository variable `DOCKERHUB_USERNAME` to match the server's `HUB_USER`. Clear any old `AUTO_DEPLOY=false` pause.

## 2. Run the installer once in Windows PowerShell

```powershell
Set-Location C:\Programming\PROJECTS\DevPartner
.\deploy\github-actions\setup.ps1
```

Enter the public EC2 IPv4. The installer uses `C:\keys\devpartner.pem` by default. If prompted for Docker login, paste the **Read-only** token. Wait for **EC2 is ready**.

The [Windows installer](setup.ps1) copies only three scripts. The [Ubuntu installer](setup-ec2.sh) checks your existing site, installs [ORAS](install-oras.sh) and enables the update timer. It leaves the database, app credentials and certificates in place. Keep the private registry login available to root for automatic pulls.

## 3. Publish the simplified workflow

On the first push after switching to this setup, review the staged changes and run the following from the project root on `main`.

```powershell
git add -- .github/workflows/ci-cd.yml deploy/github-actions README.md ARCHITECTURE.md
git diff --cached --stat
git commit -m "Deploy DevPartner from Docker Hub on pushes to main"
git push origin main
```

Open [DevPartner Actions](https://github.com/deepanshu-chaurasia29/DevPartner/actions). A successful run confirms the new build is publicly reachable and both login providers are enabled. From now on, just push your normal commits to `main`. Pull requests run tests only.

## How updates work

- The [workflow](../../.github/workflows/ci-cd.yml) publishes the backend, frontend and [production Compose file](../../docker-compose.prod.yml) as a matched version. Only then does it update the mutable Docker Hub tag `deploy-main`. Protect write access to that repository. The optional variable `AUTO_DEPLOY=false` pauses future push releases. A manual run on main still publishes a release.
- The [EC2 script](release.sh) checks the tag roughly once a minute. It downloads a changed release by digest, compares it with the server's approved Compose template and switches only the API and web containers. A release can interrupt sign-ins and calls. Database migrations and server configuration changes still need a separate review.
- If local health checks fail, EC2 tries to restore the previous version. It remembers the failed attempt to prevent repeated restarts. Retry a corrected release by pushing again or running the workflow again on main. A public check timeout alone does not trigger rollback. The [public check](verify-live.sh) waits up to ten minutes for the exact build and a healthy session.
- EC2 keeps the two most recent working application versions. The optional `DOCKERHUB_CLEANUP_TOKEN` enables [cleanup](hub-retention.mjs) of older verified tags beyond five releases. Without it no Docker Hub tags are deleted.

## If a release stalls

On EC2, inspect the timer and its latest logs.

```bash
sudo systemctl status devpartner-update.timer
sudo journalctl -u devpartner-update.service -n 30 --no-pager
```

Check [public HTTPS](https://mydevpartner.online/api/session), Docker Hub login and free disk space. A timeout can occur if port 443 only allows your own IP. Keep SSH restricted to your own IP. To pause the server itself, use `sudo systemctl stop devpartner-update.timer`. This leaves an active release running. Resume with `sudo systemctl start devpartner-update.timer`.
