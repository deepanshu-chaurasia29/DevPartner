# DevPartner on your existing EC2 instance

Use this for **a fresh Ubuntu 24.04 EC2 instance and a new empty database**. Your local accounts and messages stay on your PC. If you need those accounts online on day one, follow the [manual Docker guide with the restore option](../docker-ec2.md#4-initialize-postgresql-once) from the beginning instead. Do not combine the two installations.

## 1. Check EC2 and your domain

In the AWS console open **EC2 → Instances → your instance**. Copy its **public IPv4** and **private IPv4**. Use a fixed Elastic IP if available. In your DNS provider, point one DNS-only A record like `app.yourdomain.com` at the public IP. Do not use a web proxy or a stale AAAA record. This setup issues a certificate for that hostname.

Under **Security → security group → Edit inbound rules**, check these ports.

| Source | Allow |
| --- | --- |
| My IP only | TCP 22 for SSH |
| Anywhere IPv4 | TCP 80 and 443 for the website and HTTPS |
| Anywhere IPv4 | TCP 3478 and 5349, UDP 3478 and UDP 49152–49251 for TURN |

Keep PostgreSQL 5432, Spring Boot 8090 and Vite 5173 closed. Leave normal outbound internet access enabled. The full [AWS network guide](../aws-ec2.md#2-enable-https-and-voice-traffic) has the individual rules.

## 2. Set the two login callbacks

Replace `app.yourdomain.com` with your actual hostname. Use production OAuth apps so localhost can keep its own settings. Use fresh secrets for any credentials previously shared.

- [Google Auth Platform](https://console.cloud.google.com/auth/clients) → web client → Authorized redirect URIs → `https://app.yourdomain.com/login/oauth2/code/google`
- [GitHub OAuth Apps](https://github.com/settings/developers) → your app → Authorization callback URL → `https://app.yourdomain.com/login/oauth2/code/github`

Keep both client IDs and secrets ready. Enter them only at the private SSH prompts in step 4.

## 3. Upload from Windows

Open PowerShell. Replace the key path, IP and website name below. Confirm that the DNS result matches your public IPv4. Verify the SSH fingerprint against the EC2 system log when connecting for the first time.

```powershell
Set-Location C:\Programming\PROJECTS\DevPartner
$key = 'C:\keys\devpartner.pem'
$ip = 'YOUR_PUBLIC_IPV4'
Resolve-DnsName app.yourdomain.com -Type A
scp -i $key .\deploy\devpartner-ec2.tar.gz "ubuntu@$($ip):devpartner-ec2.tar.gz"
ssh -i $key "ubuntu@$ip"
```

The filename after the colon is relative to the Ubuntu user's home directory. If Windows reports **UNPROTECTED PRIVATE KEY FILE**, check `icacls.exe $key`. The key should be owned by your Windows account and private to it. Follow [AWS's private key permission instructions](https://docs.aws.amazon.com/AWSEC2/latest/UserGuide/troubleshooting-connect.html) for that file only. Leave the SSH security group restricted to your IP.

## 4. Install on Ubuntu

Once the prompt shows `ubuntu@...`, paste this block. Stop if any command fails. It assumes a fresh host using Ubuntu's Docker packages.

```bash
sudo apt update &&
sudo apt install -y docker.io docker-compose-v2 certbot openssl curl &&
sudo systemctl enable --now docker &&
mkdir -p ~/devpartner-release &&
tar -xzf ~/devpartner-ec2.tar.gz -C ~/devpartner-release &&
cd ~/devpartner-release &&
sudo bash deploy/docker/setup.sh
```

The script asks for the hostname without `https://`, public IPv4, private IPv4 and both providers' IDs and secrets. Hidden fields show no characters while you paste. Type `FRESH` only if you want an empty cloud database. Follow Certbot's email and terms prompts.

The script pulls the four images, configures HTTPS, generates the database and TURN credentials, creates the schema through V10 and checks the session API. It stores the deployment in `/opt/devpartner`. Keep its environment files private. If validation fails, check the error and rerun the setup after correcting the input. If schema creation failed, investigate first. Do not delete the database volume.

## 5. Test your website

Open `https://app.yourdomain.com`. On the server check the containers and certificate renewal.

```bash
cd /opt/devpartner
sudo docker compose ps
sudo certbot renew --dry-run
```

Expect `db`, `api`, `web` and `coturn` running. Test Google and GitHub with two different accounts. Connect them, accept the request and send a chat. Make one voice call between Wi-Fi and a phone with Wi-Fi off. Check that both users can hear each other. The first call is forced through TURN.

**After that call succeeds**, switch to normal routing during a break. The API will restart, so sign in again.

```bash
cd /opt/devpartner
sudo sed -i 's/^VOICE_RELAY_ONLY=true$/VOICE_RELAY_ONLY=false/' api.env
sudo docker compose up -d --no-deps --force-recreate api
```

If something fails, check `sudo docker compose logs --tail 40 api web coturn` inside `/opt/devpartner`. Keep logs and secrets private. Use [the backup instructions](../docker-ec2.md#7-updates-and-data-safety) before storing real user data. Do not use `docker compose down -v` as it can erase the database volume.

This release contains the locally built JAR and React files available on 31 December 2026. Rebuild and repackage both after code changes. This first-install script does not update a live system.
