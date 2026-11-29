# Google OAuth release preparation

CirraMount currently requests the full Google Drive `drive` scope so a mount can read and manage ordinary files across the user's Drive. Google classifies this as a restricted scope. A verified website alone does not grant OAuth access; the production OAuth consent screen and this scope require review. See [Google's scope list](https://developers.google.com/workspace/drive/api/guides/api-specific-auth) and [production requirements](https://developers.google.com/identity/protocols/oauth2/production-readiness/policy-compliance).

1. Create a production Google Cloud project owned by the CirraMount publisher. Enable the Drive API and create an OAuth client of type **Desktop app**. Keep a separate project for development and testing.
2. Configure the consent screen with the CirraMount name, publisher contact, owned home-page domain, privacy policy, terms and accurate explanation of the full Drive scope. Verify domain ownership in Google Search Console.
3. Demonstrate the consent and mount use case for Google's verification review. Submit the restricted scope for review before distributing a public sign-in build. Follow any security-assessment requirements Google applies to the actual data flow; CirraMount's provider data is intended to stay on the user's computer.
4. Package the approved Desktop client JSON by setting `CIRRAMOUNT_GOOGLE_OAUTH_JSON=/absolute/path/client.json` when running `scripts/package-deb.sh` or `scripts/package-rpm.sh`. The build validates its `installed` client fields and embeds it in the app jar. The Desktop client secret is part of a public client and cannot be treated as a private server secret.
5. Test a fresh installation using a Google account outside the project's test-user list. Confirm the publisher name, scope disclosure, token refresh, mount, upload and removal. Keep the optional per-user client import for advanced users.

No production Desktop client JSON is checked into this repository. The current build falls back to one-time **Google app setup…** until the publisher supplies a client. OAuth review and public access cannot be completed from a source checkout alone.
