# NiteLM Privacy Policy

**Effective date:** December 5, 2026.

AllNite Co. provides NiteLM. This policy applies to NiteLM version 1.0.0 when that version becomes available. Contact us at hello.allniteco@gmail.com about privacy or to request deletion of an offensive-content report.

## What stays on your device

NiteLM generates responses on your device. It stores chats, settings, and installed models in app-private storage. It does not require an account, include advertising or analytics, or send your chats to an AI service. Android cloud backup is disabled for NiteLM. You can delete chats and installed models in the app.

## Model downloads

When you choose to download an AI model, NiteLM connects to Hugging Face and its authorized download hosts over HTTPS. Those services receive your IP address, the requested model file, and ordinary connection information needed to deliver the download. NiteLM does not attach prompts or conversations to model downloads. Once a compatible model is installed, inference works offline.

## Voice conversations (NiteLM Live)

*Draft: applies once NiteLM Live is part of a released version. Not in effect for version 1.0.0.*

NiteLM Live uses your microphone only while the Live screen is open and you have granted microphone permission. Speech recognition, the AI response and speech synthesis all run on your device. NiteLM does not record, store, or send your voice audio. What you say is turned into text and kept in the conversation like a typed message, so you can review and delete it in the app. Leaving the app ends the session and turns the microphone off.

## Offensive-content reports

When reporting is enabled, you can voluntarily report an AI response from its message menu. NiteLM previews the excerpt before you send it. A report contains up to 1,000 UTF-16 units of the selected response, a randomly generated report identifier, and the offensive-AI-output category. NiteLM does not attach your prompt, other messages, profile, or vault records. The excerpt itself may contain information you previously shared with the app. Review it before sending.

When reporting is enabled, reports go over HTTPS to the AllNite Co. receiver hosted on Cloudflare Workers. Cloudflare processes ordinary network information such as your IP address. The receiver uses the IP address for short-term rate limiting and does not store it with your report. The receiver stores the excerpt, report identifier, and receipt and review timestamps in a restricted Cloudflare D1 database. Authorized operators review reports to investigate offensive responses and improve safeguards. We do not sell reports or use them for advertising.

Reports become eligible for deletion after 30 days and are removed by scheduled hourly cleanup. Cloudflare D1's free-tier recovery history can retain deleted records for up to seven more days. To request earlier deletion, email hello.allniteco@gmail.com with the approximate date and time you sent the report and a brief description that helps us locate it. Avoid sending private chat or vault content. Once we identify the report, we can delete it from the active database. Copies in provider recovery history expire on Cloudflare's recovery schedule.

## Sharing and legacy NiteScan recovery

If you share a response or export data, you choose where it goes. The destination's privacy practices apply to that copy. Deleting a chat or other data from NiteLM does not delete copies already shared or exported.

After a compatible update from NiteScan, you may be able to export supported legacy documents and vault records on your device. Vault export requires device authentication and access to the original Android vault key. The app writes readable copies only to the destination you choose and leaves the original files in place. Keep exported copies in a protected location.

## Changes and contact

We will post updates to this policy on this page. For privacy questions or report deletion requests, contact AllNite Co. at hello.allniteco@gmail.com.
