# Psiphon Abulix (سایفون ابولیکس)

Fork of the Shir-o-Khorshid Android client (GPL-3.0, Psiphon-based) with:
- animated dashboard (aurora, live orb, real-time speed graph)
- real CDN-edge IP scanner (up to 100,000 IPs) -> top 5/10 -> copy / apply to settings / connect
- 30-day usage ledger (stored locally)
- robust GitHub Actions build (optional secrets never fail the build, release->debug fallback, fixed signing key)

## Build
Upload the whole repo to GitHub -> Actions -> "Build Abulix" -> Run workflow. APK: Artifacts + Releases.

## IMPORTANT: connecting needs Psiphon credentials
The build succeeds without them, but the app can only reach Psiphon servers if you add these
repo Secrets (Settings > Secrets and variables > Actions): PSIPHON_PROPAGATION_CHANNEL_ID,
PSIPHON_SPONSOR_ID, and either FETCH_SERVER_LIST_SCRIPT or PSIPHON_REMOTE_SERVER_LIST_URLS_JSON
+ PSIPHON_REMOTE_SERVER_LIST_SIGNATURE_PUBLIC_KEY (+ PSIPHON_SERVER_ENTRY_SIGNATURE_PUBLIC_KEY,
PSIPHON_SERVER_ENTRY_EXCHANGE_OBFUSCATION_KEY). These are issued by Psiphon / the Shir-o-Khorshid team.
Optional: MAXMIND_LICENSE_KEY, KS_BASE64 + KS_PASS (own signing key).

## Credentials inside the app
If the build has no Psiphon secrets, open the app and tap the orb: a screen lets you paste the values as JSON
(PropagationChannelId, SponsorId, RemoteServerListSignaturePublicKey, RemoteServerListURLs, ServerEntrySignaturePublicKey,
ExchangeObfuscationKey, EmbeddedServerEntries). No rebuild needed.
