#!/usr/bin/env python3
"""Regression and syntax sanity guard for DialogsActivity top Liquid Glass header."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
RAW = ROOT / "TMessagesProj/src/main/res/raw"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def balanced_delimiters(source: str) -> bool:
    stack = []
    pairs = {")": "(", "}": "{", "]": "["}
    in_string = False
    in_char = False
    in_line_comment = False
    in_block_comment = False
    escape = False
    i = 0
    n = len(source)
    while i < n:
        ch = source[i]
        nxt = source[i + 1] if i + 1 < n else ""
        if in_line_comment:
            if ch == "\n":
                in_line_comment = False
        elif in_block_comment:
            if ch == "*" and nxt == "/":
                in_block_comment = False
                i += 1
        elif in_string:
            if escape:
                escape = False
            elif ch == "\\":
                escape = True
            elif ch == '"':
                in_string = False
        elif in_char:
            if escape:
                escape = False
            elif ch == "\\":
                escape = True
            elif ch == "'":
                in_char = False
        else:
            if ch == "/" and nxt == "/":
                in_line_comment = True
                i += 1
            elif ch == "/" and nxt == "*":
                in_block_comment = True
                i += 1
            elif ch == '"':
                in_string = True
            elif ch == "'":
                in_char = True
            elif ch in "({[":
                stack.append(ch)
            elif ch in ")}]":
                if not stack or stack[-1] != pairs[ch]:
                    return False
                stack.pop()
        i += 1
    return not stack and not in_string and not in_char and not in_block_comment


tuning = read(JAVA / "app/exteraless/appearance/LiquidGlassTuning.java")
header_shader = read(RAW / "liquid_glass_header_shader.agsl")
effect = read(JAVA / "org/telegram/ui/Components/blur3/LiquidGlassEffect.java")
drawable = read(JAVA / "org/telegram/ui/Components/blur3/drawable/BlurredBackgroundDrawable.java")
provider = read(JAVA / "org/telegram/ui/Components/blur3/drawable/color/impl/BlurredBackgroundProviderImpl.java")
action_bar = read(JAVA / "org/telegram/ui/ActionBar/ActionBar.java")
simple_action_bar = read(JAVA / "org/telegram/ui/ActionBar/SimpleActionBar.java")
simple_text = read(JAVA / "org/telegram/ui/ActionBar/SimpleTextView.java")
menu_overlay_host = read(JAVA / "org/telegram/ui/ActionBar/MenuOverlayHost.java")
menu_overlay = read(JAVA / "org/telegram/ui/ActionBar/SimpleActionBarMenuOverlay.java")
item_options = read(JAVA / "org/telegram/ui/Components/ItemOptions.java")
search_field = read(JAVA / "org/telegram/ui/Components/FragmentSearchField.java")
dialogs = read(JAVA / "org/telegram/ui/DialogsActivity.java")
topics = read(JAVA / "org/telegram/ui/TopicsFragment.java")
side_panel = read(JAVA / "org/telegram/ui/RightSlidingDialogContainer.java")
popup_window = read(JAVA / "org/telegram/ui/ActionBar/ActionBarPopupWindow.java")
menu_item = read(JAVA / "org/telegram/ui/ActionBar/ActionBarMenuItem.java")
menu_sub_item = read(JAVA / "org/telegram/ui/ActionBar/ActionBarMenuSubItem.java")
chats_config = read(ROOT / "TMessagesProj/src/main/kotlin/app/exteraless/chats/ChatsConfig.kt")
oe_chats = read(JAVA / "app/exteraless/settings/OpenExteraChatsActivity.java")

REQUIRED_UNIFORMS = [
    "uniform shader img;",
    "uniform float2 center;",
    "uniform float2 size;",
    "uniform float4 radius;",
    "uniform float thickness;",
    "uniform float refract_index;",
    "uniform float refract_intensity;",
    "uniform float glass_press;",
    "uniform float glass_highlight;",
    "uniform float glass_light_angle;",
    "uniform float glass_motion;",
    "uniform float glass_adaptive;",
    "uniform float4 foreground_color_premultiplied;",
]

checks = {
    "Balanced braces, parens, and quotes across all 13 touched files": all(
        balanced_delimiters(src)
        for src in (tuning, header_shader, effect, drawable, provider, action_bar, simple_action_bar, simple_text, menu_overlay, item_options, search_field, dialogs, popup_window)
    ),
    "Header Liquid Glass AGSL shader declares all runtime uniforms and crystal refraction with wide-pill glint compensation and no milky dome wash": (
        all(u in header_shader for u in REQUIRED_UNIFORMS)
        and "half4 main(in float2 fragCoord)" in header_shader
        and "circleMap(" in header_shader
        and "mirrorSideUV" in header_shader
        and "mirrorVertUV" in header_shader
        and "lightWallBoost" in header_shader
        and "contrastVeil" in header_shader
        and "pillWeight" in header_shader
        and "offDiagTopRight" in header_shader
        and "offDiagBotLeft" in header_shader
        and "darkGlintScale" in header_shader
        and "domeSheen" not in header_shader
    ),
    "LiquidGlassEffect selects liquid_glass_header_shader only for headerGlassLens": (
        "public LiquidGlassEffect(RenderNode node, boolean elasticPillLens, boolean headerGlassLens)" in effect
        and "R.raw.liquid_glass_header_shader" in effect
        and "R.raw.liquid_glass_pill_shader" in effect
        and "R.raw.liquid_glass_shader" in effect
    ),
    "BlurredBackgroundDrawable wires headerGlassLens with setting-driven optics and fallback rim protection": (
        "public BlurredBackgroundDrawable setHeaderGlassLens(boolean enabled)" in drawable
        and "new LiquidGlassEffect(renderNodeFill, false, true)" in drawable
        and "if (!(elasticPillLens || headerGlassLens) || !isLiquidGlassEffectEnabled())" in drawable
        and "headerGlassLens ? 0.40f : 0.20f" in drawable
        and "LiquidGlassTuning.thicknessDp(headerGlassLens)" in drawable
        and "LiquidGlassTuning.headerRefractionScale()" in drawable
        and "LiquidGlassTuning.headerShine()" in drawable
        and "LiquidGlassTuning.sanitizeRimStroke" in drawable
    ),
    "LiquidGlassTuning exposes setting-scaled crystal header optics (tintAlphaHeader, thicknessDp, headerShine, headerRefractionScale)": (
        "public static float tintAlphaHeader(boolean dark, float original)" in tuning
        and "public static int thicknessDp(boolean headerLens)" in tuning
        and "public static float headerShine()" in tuning
        and "public static float headerRefractionScale()" in tuning
    ),
    "BlurredBackgroundProviderImpl uses clear crystal dialogsHeaderGlass (no matte solveSrcColor milk) and outline-free dark dialogsMenuGlass": (
        "public static BlurredBackgroundProvider dialogsHeaderGlass(Theme.ResourcesProvider resourcesProvider)" in provider
        and "public static BlurredBackgroundProvider dialogsMenuGlass(Theme.ResourcesProvider resourcesProvider)" in provider
        and "if (!checkBlurEnabled(r))" in provider
        and "LiquidGlassTuning.tintAlphaHeader(" in provider
        and "ColorUtils.setAlphaComponent(crystalTarget, a)" in provider
        and "liftedTarget" not in provider
        and "0x18FFFFFF" not in provider
        and "0x10FFFFFF" not in provider
    ),
    "Selection mode draws a glass pill under the close button, which is a plain ImageView and not a menu item": (
        "} else if (child instanceof ImageView) {"
        in action_bar.split("private void drawActionModeGlassPills(")[-1].split("public void addColorKeys(")[0]
    ),
    "Selection mode draws a glass pill under the NumberTextView counter and redraws it with its digits": (
        "} else if (child instanceof org.telegram.ui.Components.NumberTextView) {"
        in action_bar.split("private void drawActionModeGlassPills(")[-1].split("public void addColorKeys(")[0]
        and "target instanceof org.telegram.ui.Components.NumberTextView" in action_bar
    ),
    "SimpleTextView exposes full content width including drawables and gravity": (
        "public int getFullContentWidth()" in simple_text
        and "public int getGravity()" in simple_text
        and "leftDrawable.getIntrinsicWidth()" in simple_text
        and "rightDrawable.getIntrinsicWidth()" in simple_text
    ),
    "FragmentSearchField preserves blurred background visibility, enables active header lens, and animates tactile press swell": (
        "private float blurredBackgroundVisibility;" in search_field
        and "applyBlurredBackgroundVisibility();" in search_field
        and "drawable.setHeaderGlassLens(true);" in search_field
        and "ANIMATOR_ID_GLASS_PRESSED" in search_field
        and "blurredBackgroundDrawable.setElasticPressProgress" in search_field
    ),
    "ActionBar supports compact title pill, menu glass color provider crossfade, and tactile press optics across back, title, and menu pills": (
        "public void setHeaderGlassLens(boolean enabled)" in action_bar
        and "public void setCompactGlassTitlePill(boolean enabled)" in action_bar
        and "public void setMenuGlassColorProvider(" in action_bar
        and "animatorBackGlassPressed" in action_bar
        and "animatorMenuGlassPressed" in action_bar
        and "animatorTitleGlassPressed" in action_bar
        and "glassTitleRestRect" in action_bar
        and "canvas.scale(pressScale, pressScale" in action_bar
        and "private void drawCompactTitleGlassPill(" in action_bar
        and "compactCenterX = springTitleCenterX(" in action_bar
        and "backButtonImageView.setTranslationX(dp(2));" in action_bar
        and "(chatAvatarContainer != null || compactGlassTitlePill) && !actionModeVisible && !isSearchFieldVisible" in action_bar
    ),
    "SimpleActionBarMenuOverlay and ItemOptions expose public openInOverlay morphing and intra-menu slide selection": (
        "public void open(MenuOverlayHost bar, @Nullable ActionBarMenuItem item, ActionBarPopupWindow.ActionBarPopupWindowLayout content)" in menu_overlay
        and "public ActionBarPopupWindow.ActionBarPopupWindowLayout getContent()" in menu_overlay
        and "content.setDragSelectEnabled(true);" in menu_overlay
        and "public boolean openInOverlay(@Nullable MenuOverlayHost host, @Nullable ActionBarMenuItem item, @Nullable SimpleActionBarMenuOverlay overlay" in item_options
        and "lastLayout.setDragSelectEnabled(true);" in item_options
        and "public void setDragSelectEnabled(boolean enabled)" in popup_window
        and "canActivePageScrollVertically()" in popup_window
        and "dragHoverStrokePaint" in popup_window
    ),
    "DialogsActivity wires morphing menu overlay, dynamic blur capture expansion, and synchronized EASE_OUT_QUINT search": (
        "private boolean shouldUseDialogsHeaderGlass()" in dialogs
        and "setupHeaderGlass(actionBar, iBlur3FactoryLiquidGlass, iBlur3SourceGlass, iBlur3SourceGlassFrosted, glassEngine," in dialogs
        and "bar.setupGlass(factory, BlurredBackgroundProviderImpl.dialogsHeaderGlass(resourceProvider), isForum);" in dialogs
        and "actionBar.setCompactGlassTitlePill(true);" in dialogs
        and "bar.setMenuGlass(menuFactory, menuSource);" in dialogs
        and "BlurredBackgroundProviderImpl.dialogsMenuGlass(resourceProvider)" in dialogs
        and "showDialogsOptionsMenu(ItemOptions io)" in dialogs
        and "optionsItem.setDragOpenMenu(true);" in dialogs
        and "actionBar.getOpenMenuOverlay() != null" in dialogs
        and "actionBar.isMenuOverlayOpened()" in dialogs
        and "shouldUseDialogsHeaderGlass() ? CubicBezierInterpolator.EASE_OUT_QUINT : CubicBezierInterpolator.EASE_OUT" in dialogs
        and "dialogsTopFadeView" in dialogs
        and "topFadeDrawable.setOverrideFadeColor(getThemedColor(Theme.key_windowBackgroundWhite));" in dialogs
        and "checkUi_searchFieldStyle();" in dialogs
        and "getRightSlidingProgress()" in dialogs
        and "(headerGlass && (child instanceof ViewPage || child == searchViewPager))" in dialogs
    ),
    "Forum topics: the list goes under a glass header, in the side panel on the glass of the chat list that captures both lists": (
        "glassHeader = app.exteraless.appearance.LiquidGlassTuning.isActive() && !app.exteraless.appearance.M3SurfaceHelper.isMaterial3OpaqueChrome()" in topics
        and "parentDialogsActivity.setupPanelHeaderGlass(actionBar, recyclerListView);" in topics
        and "DialogsActivity.setupHeaderGlass(actionBar, iBlur3FactoryLiquidGlass," in topics
        and "top += getGlassHeaderHeight();" in topics
        and "panel.captureUnderHeader(canvas, position, contentView, 255 - searchViewAlpha);" in dialogs
        and "glassEngine.addScrolledView(list);" in dialogs
        and "canvas.restoreToCount(saveCount); // the list leaves a save of its own open" in dialogs
        and "isUnderHeader() ? 0 :" in side_panel
    ),
    "Header glass tames 3x slate over-saturation, preserves continuous crystal menu morph without corner glare artifacts, hover uses directional glass pill, and drag-out dismisses menus per ChatsConfig": (
        "clamp(optHalf / 23.0, 1.0, 3.6)" in header_shader
        and "cardWeight" in header_shader
        and "mirrorScale" in header_shader
        and "rimProfile" in header_shader
        and "deSatScale" in header_shader
        and "half3(0.92, 0.96, 1.0)" in header_shader
        and "default boolean isHeaderGlassLensEnabled()" in menu_overlay_host
        and "glass.setHeaderGlassLens(bar.isHeaderGlassLensEnabled());" in menu_overlay
        and ".setHeaderGlassLens(headerGlassLens)" in action_bar
        and "public boolean isHeaderGlassLensEnabled()" in action_bar
        and "public boolean isHeaderGlassLensEnabled()" in simple_action_bar
        and "crystalMenu" in provider
        and "setHeaderGlassLens(false)" not in menu_overlay
        and "setHeaderGlassLens(false)" not in action_bar
        and "setLiquidOptics(0.08f" not in menu_overlay
        and "setLiquidOptics(0.08f" not in action_bar
        and "public void setUseCustomGlassHover(boolean enabled)" in menu_sub_item
        and "applyCustomGlassHoverToTree(" in popup_window
        and "dragHoverFillPaint.setShader(new LinearGradient(" in popup_window
        and "dragHoverStrokePaint.setShader(new LinearGradient(" in popup_window
        and "ChatsConfig.dismissMenuOnDragOut()" in menu_item
        and "ChatsConfig.dismissMenuOnDragOut()" in popup_window
        and "ChatsConfig.dismissMenuOnDragOut()" in item_options
        and "val dismissMenuOnDragOut" in chats_config
        and "OEChatsDismissMenuOnDragOut" in oe_chats
    ),
    "Glass menus collapse GapView items cleanly across popups and rounded settings cards drop legacy greydivider bars": (
        lambda repo: (
            (lambda glass_menu, menu_inj, back_menu, chat_notif, dialogs, chat, base_neko, dc, passcode, notice: (
                "setCollapsedForGlass" in popup_window
                and "isCollapsedForGlass" in popup_window
                and "setMeasuredDimension(w, 0)" in popup_window
                and "((GapView) view).isCollapsedForGlass()" in popup_window
                and "((GapView) child).isCollapsedForGlass()" in popup_window
                and "ItemOptions.setGapCollapsedForGlass(" in menu_overlay
                # with Liquid Glass off the groups keep their upstream separators
                and "LiquidGlassTuning.isActive()) {\n            ItemOptions.setGapCollapsedForGlass(page, true);" in menu_overlay
                and "if (collapsed && !LiquidGlassTuning.isActive()) {" in item_options
                and "collapseGapsForGlass" in item_options
                and "setGapCollapsedForGlass(" in item_options
                and "LiquidGlassTuning.isActive()" in item_options
                and "ItemOptions.setGapCollapsedForGlass(popupLayout, true)" in menu_item
                and "new ActionBarPopupWindow.GapView(" in menu_item
                and "Color.TRANSPARENT" in glass_menu
                and "setCollapsedForGlass(" in glass_menu
                and "ItemOptions.setGapCollapsedForGlass(wrapper.getSwipeBack(), true)" in menu_inj
                and "new ActionBarPopupWindow.GapView(" in back_menu
                and "setCollapsedForGlass(true)" in back_menu
                and "new ActionBarPopupWindow.GapView(" in chat_notif
                and "setCollapsedForGlass(true)" in dialogs
                and "setCollapsedForGlass(true)" in chat
                and "ShadowSectionCell" in base_neko
                and "TextInfoPrivacyCell" in base_neko
                and "AppearanceConfig.sectionRadius() > 0" in dc
                and "holder.itemView.setBackground(null)" in dc
                and "AppearanceConfig.sectionRadius() > 0" in passcode
                and "cell.setBackground(null)" in passcode
                and "AppearanceConfig.sectionRadius() > 0" in notice
                and "cell.setBackground(null)" in notice
            ))(
                (repo / "TMessagesProj/src/main/java/app/exteraless/appearance/GlassMenuHelper.java").read_text(encoding="utf-8"),
                (repo / "TMessagesProj/src/main/java/app/exteraless/plugins/menus/MenuInjector.java").read_text(encoding="utf-8"),
                (repo / "TMessagesProj/src/main/java/org/telegram/ui/Components/BackButtonMenu.java").read_text(encoding="utf-8"),
                (repo / "TMessagesProj/src/main/java/org/telegram/ui/Components/ChatNotificationsPopupWrapper.java").read_text(encoding="utf-8"),
                (repo / "TMessagesProj/src/main/java/org/telegram/ui/DialogsActivity.java").read_text(encoding="utf-8"),
                (repo / "TMessagesProj/src/main/java/org/telegram/ui/ChatActivity.java").read_text(encoding="utf-8"),
                (repo / "TMessagesProj/src/main/java/tw/nekomimi/nekogram/settings/BaseNekoSettingsActivity.java").read_text(encoding="utf-8"),
                (repo / "TMessagesProj/src/main/java/tw/nekomimi/nekogram/DatacenterActivity.java").read_text(encoding="utf-8"),
                (repo / "TMessagesProj/src/main/java/tw/nekomimi/nekogram/settings/NekoPasscodeSettingsActivity.java").read_text(encoding="utf-8"),
                (repo / "TMessagesProj/src/main/java/tw/nekomimi/nekogram/config/cell/ConfigCellNotice.java").read_text(encoding="utf-8"),
            )
        )
    )(__import__("pathlib").Path(__file__).resolve().parents[1]),
    "Overflow three-dot menus with custom click listeners or setLongClickEnabled(false) support drag-open and glass hover": (
        lambda am, sam, ga, ac, ap, ca, cp, ep, sa: (
            "customClickListener && !isSubMenuShowing()" in menu_item
            and "void setDefaultMenuClickListener(" in menu_item
            and "popupLayout.setDragSelectEnabled(true);" in menu_item
            and "setDefaultMenuClickListener(" in am
            and "setDefaultMenuClickListener(" in sam
            and "public void onViewAdded(View child)" in popup_window
            and "otherItem.setDragOpenMenu(true);" in ga
            and "optionsButton.setDragOpenMenu(true);" in ac
            and "optionsButton.setDragOpenMenu(true);" in ap
            and "selectedMenuItem.setDragOpenMenu(true);" in ca
            and "optionsItem.setDragOpenMenu(true);" in ca
            and "menuItem.setDragOpenMenu(true);" in cp
            and "optionsButton.setDragOpenMenu(true);" in ep
            and "optionsButton.setDragOpenMenu(true);" in sa
            and all(
                balanced_delimiters(src)
                for src in (am, sam, menu_item, ga, ac, ap, ca, cp, ep, sa)
            )
        )
    )(
        read(JAVA / "org/telegram/ui/ActionBar/ActionBarMenu.java"),
        read(JAVA / "org/telegram/ui/ActionBar/SimpleActionBarMenu.java"),
        read(JAVA / "org/telegram/ui/GroupCallActivity.java"),
        read(JAVA / "org/telegram/ui/Components/AlertsCreator.java"),
        read(JAVA / "org/telegram/ui/Components/AudioPlayerAlert.java"),
        read(JAVA / "org/telegram/ui/Components/ChatAttachAlert.java"),
        read(JAVA / "org/telegram/ui/Components/ColorPicker.java"),
        read(JAVA / "org/telegram/ui/Components/EmojiPacksAlert.java"),
        read(JAVA / "org/telegram/ui/Components/StickersAlert.java"),
    ),
    "Centered ChatActivity avatar header keeps avatar icon visible through overlay morph/wobble and shares ActionBarMenuItem drag-hover highlight": (
        lambda chat, avatar_container: (
            "default View getMenuPillExtraView()" in menu_overlay_host
            and "private View getCenteredPillAvatarView()" in action_bar
            and "public boolean isMenuAvatarInOverlay()" in action_bar
            and "public View getMenuPillExtraView()" in action_bar
            and "drawMorphingPillIcon(" in menu_overlay
            and "bar.getMenuPillExtraView()" in menu_overlay
            and "public boolean handleExternalDragTouchEvent(" in menu_item
            and "private boolean handleDragTouchEvent(" in menu_item
            and "avatarOptionsMenuItem.handleExternalDragTouchEvent(this, event)" in avatar_container
            and "actionBar.isMenuAvatarInOverlay()" in avatar_container
            and "avatarOptionsSelectedView" not in avatar_container
            and "headerItem.setDragOpenMenu(true);" in chat
            and balanced_delimiters(chat)
            and balanced_delimiters(avatar_container)
        )
    )(
        read(JAVA / "org/telegram/ui/ChatActivity.java"),
        read(JAVA / "org/telegram/ui/Components/ChatAvatarContainer.java"),
    ),
}

for title, ok in checks.items():
    print(f"{'PASS' if ok else 'FAIL'}: {title}")

fails = [title for title, ok in checks.items() if not ok]
if fails:
    raise SystemExit(f"{len(fails)} dialogs header glass checks failed")
