# NiteLM 1.1.0 (versionCode 5)

Status 2026-12-26: built and checked, **not signed, not uploaded**.

## What's new (paste into Play, en-US)

```text
• A bigger Model Store: search Hugging Face and see what should run well on your phone
• Ask about a web page or a Wikipedia article you choose
• Save answers as Word, Markdown or text
• Alarms, timers and email drafts from a chat, always with your tap
• A calmer look, new faces and smoother text
• Downloads that resume more reliably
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

## Play declarations (submission 14, sent 2026-12-26 with the owner's approval, in review)

| Form | Before (edited 2026-08-21, for NiteScan) | Submitted |
| --- | --- | --- |
| Data safety | "No data collection declared" | Collects data: yes. **Other user-generated content**: the excerpt in an optional report to AllNite Co. (true since 1.0.0). **In-app search history**: words typed into Hugging Face and Wikipedia search. Both optional, app functionality, encrypted in transit, not marked ephemeral. Not shared: Cloudflare is a service provider and searches are user-initiated. The deletion link is the privacy page. |
| Target audience | Every age group, including 5 and under | 18 and over. NiteLM is open-ended AI chat with downloadable third-party models and web pages, and the Families policy applies while any child group is ticked. |
| Content rating | Answered for the scanner app (3+ / Everyone) | All Other App Types. AI text can contain violence, sexual content, offensive language and drugs; nothing visual and none of it the app's purpose. No user sharing, location, purchases, rewards, browser or news. Calculated: Teen, PEGI Parental guidance, USK 12+, Brazil 14+, 12+ elsewhere, the same as ChatGPT and Claude showed that day. |

## Build record

Unit tests, release lint and `bundleRelease` passed. Bundle valid (bundletool 1.18.3), ARM64 only, 16 KB aligned, no microphone
permission, no Live voice libraries. Native engine files are identical to the published 1.0.1.

Emulator, ARM64 release build run through translation, test-signed: 1.0.1 updated in place to 1.1.0 with every chat and model kept;
a real Hugging Face search and a Wikipedia lookup worked. Not run on a phone, and the update signed by Google Play is untested.
