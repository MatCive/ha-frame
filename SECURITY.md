# Security policy · Sicurezza

HA Frame runs a small web server on the tablet (port 8080) and talks to Home Assistant, so security reports
are very welcome.

## Reporting a vulnerability · Segnalare una vulnerabilità

**Please do not open a public issue.** Use GitHub's private reporting instead:
**[Report a vulnerability](https://github.com/MatCive/ha-frame/security/advisories/new)**
(repository → *Security* → *Report a vulnerability*).

**Per favore non aprire un'issue pubblica.** Usa la segnalazione privata di GitHub dal link qui sopra
(repository → *Security* → *Report a vulnerability*).

Please include the HA Frame version, Android version and steps to reproduce. You will get an answer within a
few days; fixes are shipped as a new release and reach the tablets through the automatic updates.

## Supported versions · Versioni supportate

Only the [latest release](https://github.com/MatCive/ha-frame/releases/latest) receives fixes.
Solo l'ultima versione riceve correzioni.

## Security design in short · In breve

- The web server is meant for the **local network only**; do not expose port 8080 to the Internet
  (use a VPN such as Tailscale or WireGuard for remote access).
- Photo upload/view/delete requires the **photo PIN** (generated at first start); tablet controls and the
  diagnostic log require the optional **administration PIN**. After 5 wrong PINs a client is locked out for 5 minutes.
- Updates are installed only if the SHA-256, package name and version match `latest.json` and the APK is signed
  with the same key as the installed app.
- The Home Assistant token is stored only on the device and sent only to the configured Home Assistant server.
