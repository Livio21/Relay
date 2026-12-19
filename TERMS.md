# Terms of use

Relay is a personal, noncommercial music player. This page is the project's
usage policy; it is not legal advice.

## What Relay is

Relay ships **no music, no catalogue, and no service accounts**. It plays
files you already have and tracks served by source extensions you install
yourself. Extensions are separate third-party APKs; installing one is your
decision, and the project does not audit, endorse, or police what an
extension connects to or how it obtains audio.

## Your responsibility

- Use Relay for personal, noncommercial listening.
- You are responsible for the services you connect and for complying with
  whatever terms apply to you and to the extension author.
- Relay does not gate extensions on how they source music. The access
  method — official API, the provider's own app endpoints, or scraped
  pages — is the extension author's choice.

## DRM

Relay has no decryption path and does not hold licences or DRM keys. Audio
that reaches Relay still encrypted cannot play. An extension may handle the
licence, decryption, or remuxing itself and deliver a playable URL; that is
the extension author's decision and responsibility, not Relay's. This is a
technical limit on what Relay does, not a policy filter on extensions.

## Credentials

Extensions never embed keys, tokens, or accounts. Any key or login an
extension needs is entered by you in that source's settings.

## Licensing

Code is PolyForm Noncommercial 1.0.0; documentation and assets are
CC BY-NC-SA 4.0. See [LICENSE](LICENSE) and [LICENSE-DOCS](LICENSE-DOCS).
