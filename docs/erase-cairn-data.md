# Erasing Longboard's data on the phone

The Settings control labeled "Delete everything" wipes Longboard's data on that phone. It is an erase, not a hide.

What it removes:

- The on-device database (`databases/cairn.db`, including the journal and wal/shm files). That database holds the decision log, usual meals, the typed endo baseline, the clinic-sender text, and setup choices.
- Encrypted preferences, including the Nightscout read token and the Gmail access token (`shared_prefs/`).
- Files, cache, code cache, and no-backup files. Saved-meal photos live under `files/saved-meals/` and are deleted with the rest of that tree.
- Log files under those trees, including `cache/logs/`, whether or not the current build wrote one.
- Shown notifications.

The wipe walks the app data directory and the external cache and files directories and deletes their contents. A unit test builds a temporary tree with a database, a preferences file, a decision log, a cache log, and code cache, runs the same wipe, and checks that none of those files remain. A file outside that tree is left alone.

What it does not do:

- It does not revoke the Google account grant. Disconnect Gmail in Settings removes the token on the phone; revoking the grant is done in the Google account.
- It does not write to Nightscout, AAPS, or Gmail.
- There is no server copy of this data in this build, so there is nothing remote to erase.

After the wipe, setup starts over. The official carb table is part of the APK, not user data, so it is unchanged.
