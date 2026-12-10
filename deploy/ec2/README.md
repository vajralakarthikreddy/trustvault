# Deploying TrustVault on AWS EC2

The app is one jar file. MongoDB Atlas holds all data, including the file bytes in GridFS, so the EC2 instance keeps no state and S3 is not needed.

1. **Launch** an Ubuntu 24.04 instance (t3.small works well; t3.micro works but runs tight on memory). Attach an Elastic IP.
   - Security group: allow 22 from your IP only, plus 80 and 443 from anywhere. Do **not** open 8080.
2. **Atlas:** in Network Access, allow only the Elastic IP. Create a database user just for this app.
3. **Install Java and Caddy:**
   ```bash
   sudo apt update && sudo apt install -y openjdk-21-jre-headless fontconfig fonts-dejavu-core
   sudo apt install -y debian-keyring debian-archive-keyring apt-transport-https curl
   curl -1sLf 'https://dl.cloudsmith.io/public/caddy/stable/gpg.key' | sudo gpg --dearmor -o /usr/share/keyrings/caddy-stable-archive-keyring.gpg
   curl -1sLf 'https://dl.cloudsmith.io/public/caddy/stable/debian.deb.txt' | sudo tee /etc/apt/sources.list.d/caddy-stable.list
   sudo apt update && sudo apt install -y caddy
   ```
4. **Build** on your machine with `./mvnw -DskipTests package`, then copy the jar up:
   ```bash
   scp target/trustvault.jar ubuntu@YOUR_IP:/tmp/
   ```
5. **Install the app:**
   ```bash
   sudo useradd --system --home /opt/trustvault trustvault
   sudo mkdir -p /opt/trustvault /etc/trustvault
   sudo mv /tmp/trustvault.jar /opt/trustvault/ && sudo chown -R trustvault: /opt/trustvault
   sudo nano /etc/trustvault/trustvault.env      # MONGODB_URI=..., TV_LEDGER_KEY=..., TV_ADMIN_EMAIL=..., TV_ADMIN_PASSWORD=...
   sudo chmod 600 /etc/trustvault/trustvault.env
   sudo cp deploy/ec2/trustvault.service /etc/systemd/system/
   sudo systemctl daemon-reload && sudo systemctl enable --now trustvault
   ```
6. **Set up HTTPS:** put your domain in `deploy/ec2/Caddyfile`, copy it to `/etc/caddy/Caddyfile`, then run `sudo systemctl reload caddy`.
7. **Check it:** `curl https://YOUR_DOMAIN/healthz` should return `{"status":"ok"}`.

HTTPS is required in production. The session cookie uses the `__Host-` prefix, and browsers refuse that cookie over plain HTTP.
