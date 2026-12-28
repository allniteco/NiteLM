# NiteLM 1.1.0 (versionCode 5)

Status 2026-12-27: built and checked on the PC and the emulator, **not signed, not uploaded, not yet run on a phone**.

## What's new (paste into Play, en-US)

```text
• Web search: turn it on and NiteLM looks things up before answering, with links
• Pictures: ask about a photo or screenshot, read on your phone (Qwen3.5 only)
• Have answers read aloud, or speak instead of typing
• Edit a message, start a temporary chat, back up and restore
• A bigger Model Store: search Hugging Face and see what should run well on your phone
• Save answers as Word, Markdown or text; alarms and email drafts with your tap
• A calmer look and more reliable downloads
```

## Privacy policy page (published 2026-12-26)

The public page (Google Sites) now covers what 1.1.0 sends, like the policy inside the app. What was added:

In section 3, "AI Model Downloads":

> When you browse or search for models, NiteLM asks Hugging Face for that list. It sends only the maker's name, the words you typed or the model link you pasted, together with ordinary connection information such as your IP address. Your prompts and conversations are not sent.

Section 11, "Web Pages and Wikipedia":

> "Add from the web" is used only when you ask for it. If you enter a link, NiteLM opens that one page over HTTPS, and that website receives your IP address as it would from a browser. If you enter a topic, NiteLM sends only those words to Wikipedia. The text is kept on your device, and nothing from your chats is sent.

Section 12, "Other Apps on Your Phone":

> NiteLM can fill in an alarm, a timer, a calendar event, an email or a text message. It passes this to the app on your phone that handles it, only when you tap the button. NiteLM cannot read your calendar, alarms, email or messages.

In section 6: "Wikipedia: articles you look up by topic."

### Still to publish, with the owner's yes, before 1.1.0 goes out

The page does not yet mention web search, reading aloud, voice typing, temporary chats, pictures or backups. Use the five paragraphs in
`app/src/main/assets/privacy-policy.txt` from "Web search is off until you turn it on" to "it is not encrypted", and add
"Keenable: questions you ask while web search is on" to section 6.

In Data safety, look again at "In-app search history" and "Other user-generated content": while web search is on, the person's questions go to Keenable,
which keeps them with the IP address. It is optional and starts only after the in-app explanation, but Keenable is not AllNite Co.'s contracted
service provider, so the answer to "shared" has to be decided for it.

Pictures: they stay on the phone and are never uploaded, so "Photos and videos" should stay "not collected". Reading them needs one more file from Hugging Face, like a model.

Read the store description again for any promise that nothing leaves the phone, and the content rating answer about browsing the web. The captions on
the eight store pictures were checked and are still true.

Keenable's keyless access is free and limited per IP address, and its terms are aimed at businesses. Ask them to confirm use in a public app before a wide roll-out.

## Play declarations (submission 14, sent 2026-12-26 with the owner's approval, in review)

| Form | Before (edited 2026-08-21, for NiteScan) | Submitted |
| --- | --- | --- |
| Data safety | "No data collection declared" | Collects data: yes. **Other user-generated content**: the excerpt in an optional report to AllNite Co. (true since 1.0.0). **In-app search history**: words typed into Hugging Face and Wikipedia search. Both optional, app functionality, encrypted in transit, not marked ephemeral. Not shared: Cloudflare is a service provider and searches are user-initiated. The deletion link is the privacy page. |
| Target audience | Every age group, including 5 and under | 18 and over. NiteLM is open-ended AI chat with downloadable third-party models and web pages, and the Families policy applies while any child group is ticked. |
| Content rating | Answered for the scanner app (3+ / Everyone) | All Other App Types. AI text can contain violence, sexual content, offensive language and drugs; nothing visual and none of it the app's purpose. No user sharing, location, purchases, rewards, browser or news. Calculated: Teen, PEGI Parental guidance, USK 12+, Brazil 14+, 12+ elsewhere, the same as ChatGPT and Claude showed that day. |

## Build record

Built again 2026-12-28 at 13:32 with faster replies ("Faster replies" in `LIVE_LEDGER.md`; that code is not committed yet), the new look (Crescent icon, Moonrise opening, New moon mascot), better web search and picture reading made fast enough for a phone (all in `LIVE_LEDGER.md`) and everything before them. Sign from this code, not from an earlier copy.

- Unsigned bundle: 21,956,512 bytes, SHA-256 `ba2939ea9b4532f7e16290537ccca2940746b315c4f6f31eb0739d160a4543e2`. Android Studio builds its own
  copy when signing, so the signed file has another hash; compare the signer instead (`docs/PHASE_08_RELEASE.md`).
- 178 unit tests passed, none skipped. Release lint: 0 errors. ARM64 only. All checked on this build: bundle valid (bundletool 1.18.3), 16 KB aligned, no microphone, camera or photo
  permission. The native engine has a new part (`libmtmd.so`, for pictures), so it is no longer identical to 1.0.1.
- Faster replies, this code, emulator only: the app, mascot, picture, storage, safety, prompt memory and repetition tests passed on the x86 debug copy
  (NavigationTest 16, one skipped: it needs a copy without a model; its keyboard test passes only with the emulator's stylus toolbar off, before the change too).
  On the ARM64 debug copy, run through translation: the read-ahead test with the 0.8B, and both legacy recovery tests. **Faster replies have not run on a phone.** This release file itself was not installed.
- 30 device tests passed on the emulator with the debug build before the new look. After it, on the phone in a separate copy: NavigationTest (17, one skipped: it needs saved chats),
  ConversationStorageTest and LocalSettingsTest (5), and both mascot tests. Picture and web page tests were not repeated.
- An earlier release build on the emulator, ARM64 run through translation, test-signed, installed over an earlier 1.1.0 copy: the saved chat was kept, the 205 MB picture part was downloaded in the
  app, a photo shared from Google Photos arrived, and "What breed of dog is this?" was answered with Labrador Retriever (279 s through translation, which says nothing about a phone). The answer
  ended with a false remark about the World Cup, taken from the older question in that chat. All of this was on the build of 15:46, before the smaller picture part
  (now 116 MB) and the speed fix.
- Phone, debug copy of this code: a photo is read in about 8 s with the 0.8B and 23 s with the 2B, it was 114 s before; web search and temporary chats checked (`LIVE_LEDGER.md`).
- Earlier build, not repeated: Emulator, ARM64 release build run through translation, test-signed: 1.0.1 updated in place to this build with every chat
  kept, no crash. "Who won the 2026 World Cup?" with web search on was answered correctly with two sources (246 s through translation, which
  says nothing about a phone), and reading aloud started; its sound was not heard. Done on the build before the Fast mode and file fixes, not repeated.
- Phone (debug copy of the same code): web search in Fast mode was wrong at first and is fixed; five of five answers right, median 6.5 s (`LIVE_LEDGER.md`).

Not done: the release build itself has not run on a phone, only the debug copy, and the update signed by Google Play is untested.
The Play Store icon and store pictures 1, 3 and 8 still show the old face. The new 512 px icon is `NiteLM-assets/icon-options/NiteLM-play-icon-512.png`.
