# Live Typing Preview (Live Typing Drafts)

Setting: **ExFullGram -> Chats -> Input field -> Live typing preview** (`OEChatsLiveTypingPreview`, disabled by default).
Tracked in per-account profiles (`ConfigItem` in `ChatsConfig`), searchable by `typing` / `draft`.

## Behavior

While typing in a private chat, the peer sees the **live text** of your draft in a bubble above the
input bar rather than just animated dots. When the peer types, their incoming characters appear
typewriter-style as the bubble grows in real time; sending the message morphs the bubble into the
delivered message (`morphIntoMessage()`), and stopping typing slides it down and fades it out.

## Transport

Uses Telegram's official **live drafts** constructors:

```
sendMessageTextDraftAction#3630b85a flags:# can_stop:flags.0?true keep_on_stop:flags.1?true
    random_id:long text:TextWithEntities = SendMessageAction;
messages.setTyping peer:InputPeer top_msg_id:flags.0?int action:SendMessageAction = Bool;
updateUserTyping flags:# user_id:long top_msg_id:flags.0?int action:SendMessageAction = Update;
```

- Outgoing: `LiveTypingDraftManager.sendDraft()` -> `messages.setTyping` with `sendMessageTextDraftAction`.
- Incoming: `MessagesController.processUpdateArray()` -> `LiveTypingDraftManager.onIncomingDraft()` (runs before the bot-forum pipeline so streaming bot drafts remain intact).
- Draft TTL: `message_typing_draft_ttl` from `AppGlobalConfig` (minus a 400 ms safety margin), plus immediate removal on `sendMessageCancelAction` from the peer or any new message in the chat.

## Rate Limits

The server enforces `messages.setTyping` at **20 calls / 5 s** and **40 / 30 s** per peer (`FLOOD_WAIT_%d`).
To stay safely below those limits, `LiveTypingDraftManager` applies a 260 ms keystroke debounce,
at most one update every **1.2 s** per dialog, at most **16** updates per 30 s window, truncates
drafts at 800 characters, and skips identical consecutive payloads.

Ghost Mode (`NekoConfig.sendUploadProgress == false`) blocks `messages.setTyping` inside
`ConnectionsManager`, so live drafts are automatically suppressed in Ghost Mode without extra checks.

## Limitations

- Private 1:1 user chats only. Groups and channels are excluded because the server only accepts live drafts for user peers.
- Secret chats are excluded (`messages.setEncryptedTyping` takes a boolean flag and carries no text payload).
- The peer only sees live text if their client supports `sendMessageTextDraftAction` (ExFullGram and official tdesktop/iOS/Android clients support this constructor).
- Preview lifetime is dictated by the server (`message_typing_draft_ttl`) and is not extended client-side.

## Test Mode

Because Test Mode has no server transport, `DemoBackend.sendLocalDraft()` wraps the typed text into
the same `TL_sendMessageTextDraftAction` and dispatches it through `MessagesController.processUpdateArray()`,
exercising the identical renderer, TTL logic, and animations as a live account. To make the preview
visible on a single device, the test peer echoes your own typed text as a rendering demo. There is no separate Test UI.

## Verification

- `scripts/check_*.py` — all 9 scripts pass with exit code 0.
- Built `:TMessagesProj:assembleRelease` and verified on-device installation.

## Related Appearance Setting

The bottom typing indicator itself is controlled by the separate **Appearance -> Typing bubble above keyboard**
option (`OEAppearanceTypingBubbleAtBottom`), which picks the indicator *location* while live preview supplies
its *content*. When enabled, the header subtitle ("typing...") in `ChatAvatarContainer` is suppressed to prevent duplication.
The bubble adapts to the active surface theme: Liquid Glass (native refraction), Material 3
(`M3SurfaceHelper.getCardColor` + `getOutlineVariantColor`), or classic (`chat_inBubble` / `chat_messageTextIn` / `chat_inTimeText`).

## Bubble Animation & List Spacing

- Entrance: 200 ms, `OvershootInterpolator(0.85f)`, scale 0.86 -> 1, translateY 9dp -> 0.
- Message arrival: `morphIntoMessage()` — 140 ms `EASE_IN`: the bubble collapses downward
  (translateY +6dp, scale 0.55/0.72) before the incoming message bubble renders. Standard dismissal
  (status changes to online or leaving the chat) uses `hideTyping()`, 160 ms `EASE_OUT`.
- `ChatActivity.updateTypingBubblePadding()` adds `typingBubbleExtraPadding` to the bottom padding
  of `chatListView` (180 ms, `CubicBezierInterpolator.EASE_OUT`) so the latest message stays uncovered:
  the list shifts smoothly up by the bubble height and settles back when `onHiddenListener` fires.
  When scrolled to the bottom, scroll offset is compensated to avoid visual jitter.

## Settings Search Bar Morph

The header pill is `ActionBar` in glass mode, and the search input lives inside `ActionBarMenuItem.getSearchContainer()`.
While search is open, regular menu items are hidden, so `menu.getItemsWidth()` returned 0 and collapsed
the pill behind an unbacked search field. `ActionBarMenu.getSearchItemWidth()` now reports the search
container width, and `ActionBar.checkMenuItemsWidth()` spring-animates the pill from icon width (46dp)
to the input width on screens without a chat avatar in the header (chat headers remain unchanged to avoid overlapping the avatar).

The settings search index is warmed asynchronously (`scheduleSearchIndexBuild(600)` from `createView`)
instead of running on the expansion animation frame, eliminating first-tap jank. The top spacer in the
results list was reduced to 40dp so it no longer stacks excessively with `BaseFragmentSimpleGlass.setListViewParams()`.

The search expansion runs as a single continuous glass morph rather than two disjoint layers:

- Pill alpha is no longer multiplied by menu child alpha; because the search container is the only
  visible child during expansion (`alpha` 0 -> 1), multiplying previously faded out the glass backdrop
  throughout the morph (`ActionBar.dispatchDraw`, `hasSearchItemInMenu()` gate).
- Spring width target never drops to 46dp while the search container is unmeasured.
- During the spring transition, the menu is clipped to the pill bounds and shifted to its left edge
  (`drawChild()` + `ActionBarMenu.getSearchItemLeft()`), revealing the input field synchronously with the glass capsule.
- Jelly overshoot on the pill is computed proportionally to its width rather than fixed dp.

Search result breadcrumbs (`SettingsHelper.parentPath()`) avoid repeating the root section title
(`ExFullGram > ExFullGram`), and "Message History" resolves cleanly via the `OpenExtera:messageHistory -> OEGeneralAyuMoments` alias.
