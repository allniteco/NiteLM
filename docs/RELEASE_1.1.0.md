# NiteLM 1.1.0 and 1.2.0

Status 2027-01-01: 1.1.0 (versionCode 5, signed 2026-12-28) went live on 2026-12-30. **This code is 1.2.0 (versionCode 6)**, signed in Android Studio with the same key
(signer SHA-256 `3B:47:41:5C…48:1B`): `app/release/app-release.aab`, 22,101,634 bytes, sha256 `9744a7fd1729713283b0a21ae31dc5bb69ff4decd084a272a1911c558bf2abcd`. Uploaded to production
with the new store listing in 72 languages (`NiteLM-assets/store-listing/1.2.0`: `build.py`, `listing.json`).

Tested: the same code as versionCode 5 in release form on the emulator (Android 15, arm64 translated): first start, the two shortcuts, the no-model notice and one offline answer.
Not tested: the 1.2.0 bundle itself, a phone, and in release form the widget, photos and web search. The translations were not read by native speakers.

## What's new (1.2.0, en-US; the other 71 languages are in `listing.json`)

```text
• Deep search for bigger questions: several searches, then one answer
• Skills: Study helper, Email writer, or your own
• Home screen widget and icon shortcuts
• A new icon and a livelier NiteLM
• Better answers when you ask for a comparison
• Faster replies, and many fixes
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

Written 2027-01-01 against the live page (dated December 26, 2026), the code and Keenable's own pages read that day. Nothing below is published.

Change the date at the top, then:

Section 2, replace "Your conversations are not automatically transmitted to external services." with:

> Your conversations are not transmitted to external services, except for the questions you ask while web search is on or for which you choose deep search, as described in Section 13.

Section 6, add to the list of services:

> Keenable: Web search results for questions you ask while web search is on or with deep search.

and replace "These services are not used to perform AI inference or automatically process your private conversations." with:

> These services are not used to perform AI inference. While web search is on, your questions are sent to Keenable, or to Wikipedia when Keenable gives no result, before NiteLM answers them.

After section 12, add these sections. "Changes to This Privacy Policy" becomes 18 and "Contact Information" 19.

**13. Web Search and Deep Search**

> Web search is off until you turn it on. Before it is first used, NiteLM explains what is sent and asks for your agreement. You can turn it off at any time.
>
> While it is on, NiteLM looks a question up before answering it. It sends the question, and the earlier question it continues if there is one, to Keenable (keenable.ai), a search company. Keenable also receives your IP address and the name NiteLM. If Keenable gives no result, the question is sent to Wikipedia instead. A link in your message is opened directly, and that website receives your IP address.
>
> Deep search is used only for a question you choose it for, even while web search is off. It sends the same question, and up to two more searches your device words from it, in the same way. NiteLM then opens up to five of the pages found, and those websites receive your IP address.
>
> Keenable is not operated by AllNite Co. It keeps queries, results and IP addresses, with no fixed time limit, and its terms let it use what is sent to run, improve and train its products. To ask about or delete what it holds, write to privacy@keenable.ai. Keenable Privacy Policy: https://keenable.ai/privacy
>
> Email addresses and long numbers are removed from a question first. Anything else you write in it is sent, so leave out what you want to keep private. Your answers, files, pictures, memories and the rest of the chat are not sent, and the answer is written on your device.

**14. Pictures**

> Pictures you add to a chat are read on your device by the model you downloaded and are never uploaded. NiteLM sees only the pictures you pick, or take with your phone's camera app, and asks for no photo or camera permission. It keeps a smaller copy without the place and time the camera wrote in it. A question you send with a picture is never looked up on the web. A later question in the same chat can be, if web search is on. Reading pictures needs one more download from Hugging Face, which works like a model download.

**15. Reading Aloud and Voice Typing**

> Reading aloud uses the voices installed on your phone, never one that needs the internet. Voice typing opens your phone's own speech service, which listens and hands NiteLM the text. Its provider's privacy terms apply, and NiteLM never receives the sound.

**16. Temporary Chats**

> A temporary chat is kept in memory only while it is open. It is not saved, uses no memories and adds none. Web search, if it is on, works in it too. A file you add to it is stored until you leave the chat.

**17. Backups**

> A backup is written only where you choose. It holds your saved chats, memories, project instructions, saved prompts, name, preferences, the text of added files and the pictures in your chats. It is not encrypted, so keep it in a protected location.

### Data safety, for the same submission as 1.1.0

| Data | Collected | Shared | Why |
| --- | --- | --- | --- |
| In-app search history | Yes, optional, not ephemeral, app functionality | **Change to yes**, app functionality | Questions go to Keenable, which keeps them and may train on them, so it is not a service provider. Google lets this go undeclared when the app explains it and the person agrees, and NiteLM does both; declaring it anyway is the cautious answer. Owner decides. |
| Other user-generated content | Yes, optional, as now | No, as now | The excerpt in a report; Cloudflare is a service provider. |
| Photos, files, messages, calendar | No | No | Read on the phone. An email, text or event goes to the person's own app on their tap. |
| Voice or sound | No | No | Voice typing is the phone's own service. This changes if Talk goes public. |
| Location | No | No | NiteLM does not use the IP address for it. Keenable is asked whether it does; if yes, approximate location is declared. |

"Encrypted in transit" stays yes: every address is HTTPS. The deletion link stays the privacy page, which now names Keenable's address too.

### Store description, two sentences to change

- "Internet access is needed to obtain models online and to submit voluntary online content reports." becomes: "Internet access is needed to obtain models, to submit voluntary content reports, and for optional web search, which sends your question to a search service."
- "These are text-based uses." becomes: "With a compatible model you can also ask about a photo or screenshot, read on your phone."

Its other promises (answers are made on the phone, ordinary AI use uploads no prompts) stay true. Content rating: NiteLM opens pages to read their text and shows links, but has no browser of its own, so "no browser" stays true.

### Talk: recommended to stay out of 1.1.0

It would need the microphone permission, a new answer under "Voice or sound", a section on the privacy page and its own consent step: on phones without offline speech it uses the phone's online speech service.
No real spoken question has been measured. Release builds already leave out Talk, Live and the microphone permission, so keeping it out needs no work.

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
