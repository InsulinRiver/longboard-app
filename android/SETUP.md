# Connect Gmail

Longboard only asks to read mail. It cannot send mail, write a draft, or change mail. You do not paste a client id into the app. Google matches this app by its package name and the certificate it is signed with.

Print the certificate of the build you install. For the debug keystore on this machine:

```
keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android
```

Use the SHA-1 from that listing. The SHA-256 is in the same listing.

1. Open [Google Cloud Console](https://console.cloud.google.com/) and sign in with the Google account that receives the receipt mail.
2. Create a project. Any name is fine. Stay in that project for the rest of these steps.
3. Turn on the Gmail API. In the search bar at the top, type "Gmail API", open it, and click Enable.
4. Open Google Auth platform, then Audience (this used to be called the OAuth consent screen).
5. Choose External, if it asks. Google's OAuth docs say that an external app whose consent screen is in Testing is issued a refresh token that expires after 7 days, unless the only scopes are name, email, and profile (`userinfo.email`, `userinfo.profile`, `openid`). Reading mail is not one of those. Publishing the app is what stops Google issuing those 7-day refresh tokens. Doc: https://developers.google.com/identity/protocols/oauth2#expiration
6. Add your own Google account under Test users. While the app is in Testing, only those accounts can connect.
7. Open Data access (this used to be called Scopes). Add one scope: `https://www.googleapis.com/auth/gmail.readonly`. Do not add a scope that can send, draft, or change mail.
8. Open Clients, then Create client. Choose the Android application type.
9. Package name: `io.insulinriver.cairn.test`
10. SHA-1 certificate fingerprint: the SHA-1 printed by `keytool -list -v` for this build.
11. Create the client. You can leave the client id on that page. The app does not need a copy of it.
12. Install the Longboard debug build that was signed with that certificate. Open Longboard, then Connect Gmail, and sign in with the same Google account you added as a test user.

If Google says the app is not verified, that is expected while the consent screen is in Testing. Continue only if the account is the test user you added.

If sign-in fails, the package name or the SHA-1 on the Android client does not match this build. Fix those two fields and try again. A failed sign-in is not retried by itself.

Disconnect in the app forgets that Gmail is connected on this phone. It does not turn off the permission in the Google account. To turn that off, open the Google account's third-party access list and remove Longboard.
