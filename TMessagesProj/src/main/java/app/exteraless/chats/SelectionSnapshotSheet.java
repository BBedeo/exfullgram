package app.exteraless.chats;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.core.content.FileProvider;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;

import tw.nekomimi.nekogram.helpers.MessageHelper;

/**
 * «Снимок» of selected messages, like Telegram Desktop: real ChatMessageCells on the chat wallpaper,
 * shown in a themed dialog and rendered to a PNG for the clipboard or the share sheet.
 * Pure UI: works the same in live and Test Mode accounts.
 */
public final class SelectionSnapshotSheet {

    /** Upper bound for the rendered bitmap (ARGB_8888, ~32 MB); longer selections are scaled down. */
    static final int MAX_PIXELS = 8_000_000;
    /** Messages of one sender closer than this are drawn as one bubble group, as in the chat. */
    private static final int GROUP_SECONDS = 300;

    private SelectionSnapshotSheet() {
    }

    public static void show(BaseFragment fragment, ArrayList<MessageObject> selected, ChatMessageCell paramsSource,
                            int chatWidth, int chatHeight, Drawable wallpaper, Theme.ResourcesProvider resourcesProvider) {
        Context context = fragment.getParentActivity();
        if (context == null || selected == null || selected.isEmpty()) {
            return;
        }
        ArrayList<MessageObject> messages = new ArrayList<>();
        for (MessageObject m : selected) {
            if (m != null && m.contentType == 0) { // ChatMessageCell types only, no service rows
                messages.add(m);
            }
        }
        if (messages.isEmpty()) {
            return;
        }
        Collections.sort(messages, (a, b) -> a.messageOwner.date != b.messageOwner.date
                ? Integer.compare(a.messageOwner.date, b.messageOwner.date)
                : Integer.compare(a.getId(), b.getId()));
        if (chatWidth <= 0) {
            chatWidth = AndroidUtilities.displaySize.x;
        }
        if (chatHeight <= 0) {
            chatHeight = AndroidUtilities.displaySize.y;
        }

        SnapshotView snapshot = new SnapshotView(context, chatWidth, chatHeight, wallpaper, resourcesProvider);
        int account = messages.get(0).currentAccount;
        for (int i = 0; i < messages.size(); i++) {
            MessageObject m = messages.get(i);
            boolean topNear = i > 0 && sameGroup(messages.get(i - 1), m);
            boolean bottomNear = i < messages.size() - 1 && sameGroup(m, messages.get(i + 1));
            ChatMessageCell cell = new ChatMessageCell(context, account, false, null, resourcesProvider);
            if (paramsSource != null) {
                paramsSource.copyParamsTo(cell);
            }
            cell.setDelegate(new ChatMessageCell.ChatMessageCellDelegate() {
                @Override
                public boolean canPerformActions() {
                    return false;
                }
            });
            cell.setMessageObject(m, null, bottomNear, topNear, false);
            cell.setParentViewSize(chatWidth, chatHeight);
            snapshot.column.addView(cell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }

        ScrollView scroll = new ScrollView(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec((int) (AndroidUtilities.displaySize.y * 0.6f), MeasureSpec.AT_MOST));
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), AndroidUtilities.dp(14));
            }
        });
        scroll.setClipToOutline(true);
        scroll.addView(snapshot, new FrameLayout.LayoutParams(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        FrameLayout wrap = new FrameLayout(context);
        wrap.addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 24, 4, 24, 0));

        AlertDialog.Builder builder = new AlertDialog.Builder(context, resourcesProvider);
        builder.setTitle(LocaleController.getString(R.string.OEMessagesSnapshot));
        builder.setView(wrap);
        builder.setPositiveButton(LocaleController.getString(R.string.Copy), (dialog, which) -> export(fragment, snapshot, false, resourcesProvider));
        builder.setNeutralButton(LocaleController.getString(R.string.ShareFile), (dialog, which) -> export(fragment, snapshot, true, resourcesProvider));
        builder.setNegativeButton(LocaleController.getString(R.string.Close), null);
        fragment.showDialog(builder.create());
    }

    private static boolean sameGroup(MessageObject a, MessageObject b) {
        return a.getFromChatId() == b.getFromChatId()
                && a.isOutOwner() == b.isOutOwner()
                && Math.abs(b.messageOwner.date - a.messageOwner.date) <= GROUP_SECONDS;
    }

    static float bitmapScale(int width, int height) {
        long pixels = (long) width * height;
        return pixels <= MAX_PIXELS ? 1f : (float) Math.sqrt(MAX_PIXELS / (double) pixels);
    }

    private static void export(BaseFragment fragment, SnapshotView snapshot, boolean share, Theme.ResourcesProvider resourcesProvider) {
        Bitmap bitmap;
        try {
            bitmap = snapshot.render();
        } catch (Throwable e) { // OutOfMemoryError included: report instead of crashing
            FileLog.e(e);
            bitmap = null;
        }
        if (bitmap == null) {
            BulletinFactory.of(fragment).createErrorBulletin(LocaleController.getString(R.string.OEMessagesSnapshotFailed), resourcesProvider).show();
            return;
        }
        final Bitmap result = bitmap;
        Utilities.globalQueue.postRunnable(() -> {
            File file = new File(ApplicationLoader.applicationContext.getCacheDir(), "exfullgram_snapshot.png");
            boolean ok;
            try (FileOutputStream out = new FileOutputStream(file)) {
                ok = result.compress(Bitmap.CompressFormat.PNG, 100, out);
            } catch (Exception e) {
                FileLog.e(e);
                ok = false;
            } finally {
                result.recycle();
            }
            final boolean saved = ok;
            AndroidUtilities.runOnUIThread(() -> {
                if (!saved) {
                    BulletinFactory.of(fragment).createErrorBulletin(LocaleController.getString(R.string.OEMessagesSnapshotFailed), resourcesProvider).show();
                } else if (share) {
                    shareFile(fragment, file);
                } else {
                    MessageHelper.addFileToClipboard(file, () -> {
                        if (AndroidUtilities.shouldShowClipboardToast()) {
                            BulletinFactory.of(fragment).createCopyBulletin(LocaleController.getString(R.string.OEMessagesSnapshotCopied), resourcesProvider).show();
                        }
                    });
                }
            });
        });
    }

    private static void shareFile(BaseFragment fragment, File file) {
        if (fragment.getParentActivity() == null) {
            return;
        }
        try {
            Uri uri = FileProvider.getUriForFile(ApplicationLoader.applicationContext, ApplicationLoader.getApplicationId() + ".provider", file);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("image/png");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            fragment.getParentActivity().startActivity(Intent.createChooser(intent, LocaleController.getString(R.string.ShareFile)));
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    /** Lays the cells out at the chat's width (so bubbles match the chat) and draws them scaled to fit. */
    private static final class SnapshotView extends FrameLayout {
        final LinearLayout column;
        private final int chatWidth;
        private final int tileHeight;
        private final Drawable wallpaper;
        private final Theme.ResourcesProvider resourcesProvider;
        private final Rect savedBounds = new Rect();
        private float scale = 1f;

        SnapshotView(Context context, int chatWidth, int tileHeight, Drawable wallpaper, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            this.chatWidth = chatWidth;
            this.tileHeight = tileHeight;
            this.wallpaper = wallpaper;
            this.resourcesProvider = resourcesProvider;
            setWillNotDraw(false);
            column = new LinearLayout(context) {
                @Override
                public boolean onInterceptTouchEvent(MotionEvent ev) {
                    return true; // preview only: cells never get taps, the scroll view still scrolls
                }
            };
            column.setOrientation(LinearLayout.VERTICAL);
            column.setPadding(0, AndroidUtilities.dp(8), 0, AndroidUtilities.dp(8));
            addView(column);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            column.measure(MeasureSpec.makeMeasureSpec(chatWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            scale = width > 0 ? width / (float) chatWidth : 1f;
            setMeasuredDimension(width, (int) Math.ceil(column.getMeasuredHeight() * scale));
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            column.layout(0, 0, column.getMeasuredWidth(), column.getMeasuredHeight());
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            canvas.save();
            canvas.scale(scale, scale);
            drawWallpaper(canvas, chatWidth, column.getHeight());
            super.dispatchDraw(canvas);
            canvas.restore();
        }

        Bitmap render() {
            int w = chatWidth, h = column.getHeight();
            if (w <= 0 || h <= 0) {
                return null;
            }
            float s = bitmapScale(w, h);
            Bitmap bitmap = Bitmap.createBitmap(Math.max(1, (int) (w * s)), Math.max(1, (int) (h * s)), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            canvas.scale(s, s);
            drawWallpaper(canvas, w, h);
            for (int i = 0; i < column.getChildCount(); i++) {
                View child = column.getChildAt(i);
                if (child instanceof ChatMessageCell) {
                    ((ChatMessageCell) child).drawingToBitmap = true;
                }
            }
            try {
                column.draw(canvas);
            } finally {
                for (int i = 0; i < column.getChildCount(); i++) {
                    View child = column.getChildAt(i);
                    if (child instanceof ChatMessageCell) {
                        ((ChatMessageCell) child).drawingToBitmap = false;
                    }
                }
            }
            return bitmap;
        }

        /** Chat wallpaper repeated per screen-sized tile, so long selections look like the chat, not one stretched image. */
        private void drawWallpaper(Canvas canvas, int w, int h) {
            if (wallpaper == null) {
                canvas.drawColor(Theme.getColor(Theme.key_chat_wallpaper, resourcesProvider));
                return;
            }
            wallpaper.copyBounds(savedBounds); // the drawable is shared with the chat screen
            int tile = Math.max(1, tileHeight);
            int iw = wallpaper.getIntrinsicWidth(), ih = wallpaper.getIntrinsicHeight();
            try {
                for (int top = 0; top < h; top += tile) {
                    canvas.save();
                    canvas.clipRect(0, top, w, Math.min(h, top + tile));
                    if (iw > 0 && ih > 0) {
                        float s = Math.max(w / (float) iw, tile / (float) ih);
                        int dw = (int) Math.ceil(iw * s), dh = (int) Math.ceil(ih * s);
                        int x = (w - dw) / 2, y = top + (tile - dh) / 2;
                        wallpaper.setBounds(x, y, x + dw, y + dh);
                    } else {
                        wallpaper.setBounds(0, top, w, top + tile);
                    }
                    wallpaper.draw(canvas);
                    canvas.restore();
                }
            } finally {
                wallpaper.setBounds(savedBounds);
            }
        }
    }
}
