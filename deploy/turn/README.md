# TURN for DevPartner voice calls

The voice feature uses WebRTC and DevPartner's existing STOMP endpoint. For internet calling, deploy DevPartner over HTTPS and forward WebSocket upgrades on `/ws/chat` to Spring Boot. Set `APP_ORIGIN` to the public frontend URL. Register that origin's callback URLs with Google and GitHub as described in the [project README](../../README.md).

## Run the relay

1. Use a Linux host with Docker Compose and a reachable public IPv4 address. Give its TURN hostname a direct DNS record to that IP. Use a TLS certificate for the TURN hostname.
2. Copy `turnserver.conf.example` to `turnserver.conf`. Set the hostname as `realm` and put the interface IP in both address fields. If the host is behind one-to-one NAT, also set `external-ip=PUBLIC_IP/INTERFACE_IP`. Forward relay ports without rewriting their port numbers.
3. Generate a secret with `openssl rand -hex 32`. Set `static-auth-secret` in coturn and `TURN_SHARED_SECRET` in DevPartner's backend environment to the same value. Keep both copies private. Put the certificate chain and private key in `tls/fullchain.pem` and `tls/privkey.pem` with access limited to the relay process and its administrators.
4. Allow TCP and UDP 3478, TLS on TCP 5349, and UDP 49152–49251 in the cloud and host firewalls. Run `docker compose up -d` from this directory on the Linux relay host. The host network in Compose is intended for Linux.

Set these values in the deployed backend environment and restart it.

```properties
APP_ORIGIN=https://devpartner.example.com
STUN_URLS=stun:turn.example.com:3478
TURN_URLS=turn:turn.example.com:3478?transport=udp,turn:turn.example.com:3478?transport=tcp,turns:turn.example.com:5349?transport=tcp
TURN_SHARED_SECRET=your_server_side_secret
TURN_TTL_SECONDS=7200
VOICE_RELAY_ONLY=false
```

The backend issues time-limited credentials only to participants in an accepted voice call. Keep the shared secret out of the frontend. The application can be used without a TURN configuration on loopback for local development. A public deployment requires a relay to enable calling.

## Verify across networks

1. Sign in as two accepted connections on different networks, such as Wi‑Fi and mobile data. Open their conversation and use **Call**, **Accept**, **Mute**, **Hang up**, and **Decline**.
2. Temporarily set `VOICE_RELAY_ONLY=true` on the deployed backend and make another call. Both browsers must be able to speak and hear audio through TURN. Restore `false` to let WebRTC choose a direct route when one is available.
3. Confirm the mic indicator turns off on both sides after hang-up. If the relay-only call fails, check the certificate hostname, shared secret, public-to-private IP mapping, and firewall ports.

## Costs

[coturn](https://github.com/coturn/coturn) is free software. The relay host, public IP and bandwidth depend on your hosting plan. The default ICE policy prefers connectivity across available routes, including direct connections, and TURN carries media when a relay route is selected.
