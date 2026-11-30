package app.exteraless.player;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.graphics.drawable.GradientDrawable;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.audioinfo.AudioInfo;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.io.File;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

import tw.nekomimi.nekogram.DatacenterActivity;

public class PlayerDetailsSheet extends BottomSheet {

    private static final int TYPE_SECTION = 0;
    private static final int TYPE_ROW = 1;

    private final PlayerColors colors;
    private final MessageObject messageObject;
    private final int account;
    private final RecyclerListView list;
    private final Adapter adapter = new Adapter();
    private final TextView subtitle;
    private final ArrayList<Entry> entries = new ArrayList<>();
    private final ProbeResult probe = new ProbeResult();
    private final String localPath;
    private boolean touchInList;
    private volatile boolean dismissed;

    private static final class Entry {
        final int type;
        final String label;
        final String value;

        Entry(int type, String label, String value) {
            this.type = type;
            this.label = label;
            this.value = value;
        }
    }

    private static final class ProbeResult {
        String title;
        String artist;
        String album;
        String albumArtist;
        String genre;
        String year;
        String trackNumber;
        String discNumber;
        String composer;
        String codec;
        String videoCodec;
        long audioBitRate;
        boolean audioBitRateEstimated;
        long videoBitRate;
        boolean videoBitRateEstimated;
        int sampleRate;
        int channels;
        int width;
        int height;
        float frameRate;
    }

    public PlayerDetailsSheet(Context context, MessageObject messageObject, PlayerColors colors, Theme.ResourcesProvider resourcesProvider) {
        super(context, false, resourcesProvider);
        this.messageObject = messageObject;
        this.colors = colors;
        occupyNavigationBar = true;
        drawNavigationBar = false;
        setApplyTopPadding(false);
        setApplyBottomPadding(false);
        account = messageObject.currentAccount;
        currentAccount = account;

        localPath = resolveLocalPath(messageObject, account);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(colors.surfaceLow);
        bg.setCornerRadii(new float[]{dp(28), dp(28), dp(28), dp(28), 0, 0, 0, 0});
        FrameLayout root = new FrameLayout(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int h = (int) (MeasureSpec.getSize(heightMeasureSpec) * 0.78f);
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
            }

            @Override
            public boolean dispatchTouchEvent(MotionEvent ev) {
                int action = ev.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    touchInList = ev.getY() >= list.getTop();
                }
                boolean result = super.dispatchTouchEvent(ev);
                if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) && touchInList) {
                    touchInList = false;
                    container.requestDisallowInterceptTouchEvent(false);
                }
                return result;
            }
        };
        root.setBackground(bg);
        containerView = root;

        View handle = new View(context);
        GradientDrawable handleBg = new GradientDrawable();
        handleBg.setCornerRadius(dp(2));
        handleBg.setColor(ColorUtils.setAlphaComponent(colors.onSurfaceVariant, 0x73));
        handle.setBackground(handleBg);
        root.addView(handle, LayoutHelper.createFrame(32, 4, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 18, 0, 0));

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(24), 0, dp(24), 0);

        LinearLayout titles = new LinearLayout(context);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(context);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(colors.onSurface);
        title.setText(getString(R.string.MessageDetails));
        titles.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        subtitle = new TextView(context);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        subtitle.setTextColor(colors.onSurfaceVariant);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        titles.addView(subtitle, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        header.addView(titles, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

        TextView copyChip = new TextView(context);
        copyChip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        copyChip.setTypeface(AndroidUtilities.bold());
        copyChip.setGravity(Gravity.CENTER);
        copyChip.setPadding(dp(16), 0, dp(16), 0);
        copyChip.setText(getString(R.string.Copy));
        copyChip.setTextColor(colors.onSecondaryContainer);
        copyChip.setBackground(Theme.createSimpleSelectorRoundRectDrawable(
                dp(20),
                colors.secondaryContainer,
                ColorUtils.setAlphaComponent(colors.onSecondaryContainer, 30)
        ));
        copyChip.setOnClickListener(v -> copyAll());
        header.addView(copyChip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 40, 12, 0, 0, 0));
        root.addView(header, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 72, Gravity.TOP, 0, 34, 0, 0));

        list = new RecyclerListView(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                setPadding(dp(16), dp(4), dp(16), dp(24) + getBottomInset());
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        list.setLayoutManager(new LinearLayoutManager(context));
        list.setAdapter(adapter);
        list.setClipToPadding(false);
        list.setVerticalScrollBarEnabled(false);
        list.setSelectorDrawableColor(0);
        list.setOnItemClickListener((view, position) -> {
            if (position < 0 || position >= entries.size()) {
                return;
            }
            Entry entry = entries.get(position);
            if (entry.type == TYPE_ROW && !TextUtils.isEmpty(entry.value)) {
                copyText(entry.value);
            }
        });
        root.addView(list, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.TOP, 0, 34 + 72 + 4, 0, 0));

        rebuildEntries();
        if (!TextUtils.isEmpty(localPath)) {
            probeFileAsync(localPath);
        }
    }

    @Override
    protected boolean canDismissWithSwipe() {
        return !touchInList || !list.canScrollVertically(-1);
    }

    @Override
    public void show() {
        super.show();
        AndroidUtilities.setLightNavigationBar(this, ColorUtils.calculateLuminance(colors.surfaceLow) > 0.5);
    }

    @Override
    public void dismiss() {
        dismissed = true;
        super.dismiss();
    }

    private void copyText(String text) {
        if (TextUtils.isEmpty(text)) {
            return;
        }
        AndroidUtilities.addToClipboard(text);
        BulletinFactory.of(container, resourcesProvider).createCopyBulletin(getString(R.string.TextCopied)).show();
    }

    private void copyAll() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            if (e.type == TYPE_ROW && !TextUtils.isEmpty(e.value)) {
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                sb.append(e.label).append(": ").append(e.value);
            }
        }
        if (sb.length() > 0) {
            copyText(sb.toString());
        }
    }

    private static String resolveLocalPath(MessageObject mo, int account) {
        if (mo == null || mo.messageOwner == null) {
            return null;
        }
        if (!TextUtils.isEmpty(mo.messageOwner.attachPath)) {
            File attach = new File(mo.messageOwner.attachPath);
            if (attach.exists()) {
                return attach.getAbsolutePath();
            }
        }
        File file = FileLoader.getInstance(account).getPathToMessage(mo.messageOwner);
        if (file != null && file.exists()) {
            return file.getAbsolutePath();
        }
        return null;
    }

    private void rebuildEntries() {
        entries.clear();

        MediaController mc = MediaController.getInstance();
        AudioInfo audioInfo = mc.getPlayingMessageObject() == messageObject ? mc.getAudioInfo() : null;
        TLRPC.Document doc = messageObject.getDocument();

        String docTitle = messageObject.getMusicTitle(false);
        String docArtist = messageObject.getMusicAuthor(false);
        String docFileName = null;
        int docWidth = 0;
        int docHeight = 0;
        String docVideoCodec = null;
        int docDuration = (int) Math.round(messageObject.getDuration());

        if (doc != null) {
            for (int i = 0; i < doc.attributes.size(); i++) {
                TLRPC.DocumentAttribute attr = doc.attributes.get(i);
                if (attr instanceof TLRPC.TL_documentAttributeFilename) {
                    docFileName = attr.file_name;
                } else if (attr instanceof TLRPC.TL_documentAttributeAudio && docDuration <= 0 && attr.duration > 0) {
                    docDuration = (int) Math.round(attr.duration);
                } else if (attr instanceof TLRPC.TL_documentAttributeVideo) {
                    docWidth = attr.w;
                    docHeight = attr.h;
                    docVideoCodec = attr.video_codec;
                }
            }
            if (TextUtils.isEmpty(docFileName)) {
                docFileName = FileLoader.getDocumentFileName(doc);
            }
        }

        if (docDuration <= 0 && audioInfo != null && audioInfo.getDuration() > 0) {
            docDuration = (int) Math.round(audioInfo.getDuration() / 1000.0);
        }

        String title = firstNonEmpty(docTitle, audioInfo != null ? audioInfo.getTitle() : null, probe.title);
        String artist = firstNonEmpty(docArtist, audioInfo != null ? audioInfo.getArtist() : null, probe.artist);
        String album = firstNonEmpty(audioInfo != null ? audioInfo.getAlbum() : null, probe.album);
        String albumArtist = firstNonEmpty(audioInfo != null ? audioInfo.getAlbumArtist() : null, probe.albumArtist);
        if (TextUtils.equals(albumArtist, artist)) {
            albumArtist = null;
        }
        String genre = firstNonEmpty(audioInfo != null ? audioInfo.getGenre() : null, probe.genre);
        String year = audioInfo != null && audioInfo.getYear() > 0 ? String.valueOf(audioInfo.getYear()) : probe.year;
        String trackNum = formatPair(
                audioInfo != null && audioInfo.getTrack() > 0 ? String.valueOf(audioInfo.getTrack()) : probe.trackNumber,
                audioInfo != null && audioInfo.getTracks() > 0 ? String.valueOf(audioInfo.getTracks()) : null
        );
        String discNum = formatPair(
                audioInfo != null && audioInfo.getDisc() > 0 ? String.valueOf(audioInfo.getDisc()) : probe.discNumber,
                audioInfo != null && audioInfo.getDiscs() > 0 ? String.valueOf(audioInfo.getDiscs()) : null
        );
        String composer = firstNonEmpty(audioInfo != null ? audioInfo.getComposer() : null, probe.composer);
        String comment = audioInfo != null ? trimOrNull(audioInfo.getComment()) : null;

        String headerTitle = firstNonEmpty(title, docFileName, messageObject.getMusicTitle());
        String headerSub = !TextUtils.isEmpty(artist) && !TextUtils.isEmpty(title) ? artist : headerTitle;
        if (!TextUtils.isEmpty(title) && !TextUtils.isEmpty(artist)) {
            subtitle.setText(title + " · " + artist);
        } else {
            subtitle.setText(firstNonEmpty(headerSub, getString(R.string.OEPlayerMusic)));
        }

        ArrayList<Entry> trackRows = new ArrayList<>();
        addRow(trackRows, R.string.OEPlayerDetailsTitle, title);
        addRow(trackRows, R.string.OEPlayerDetailsArtist, artist);
        addRow(trackRows, R.string.OEPlayerDetailsAlbum, album);
        addRow(trackRows, R.string.OEPlayerDetailsAlbumArtist, albumArtist);
        addRow(trackRows, R.string.OEPlayerDetailsGenre, genre);
        addRow(trackRows, R.string.OEPlayerDetailsYear, year);
        addRow(trackRows, R.string.OEPlayerDetailsTrackNumber, trackNum);
        addRow(trackRows, R.string.OEPlayerDetailsDiscNumber, discNum);
        addRow(trackRows, R.string.OEPlayerDetailsComposer, composer);
        addRow(trackRows, R.string.OEPlayerDetailsComment, comment);
        if (docDuration > 0) {
            addRow(trackRows, R.string.OEDetailsDuration, AndroidUtilities.formatShortDuration(docDuration));
        }
        appendSection(R.string.OEPlayerDetailsSectionTrack, trackRows);

        ArrayList<Entry> audioRows = new ArrayList<>();
        addRow(audioRows, R.string.OEDetailsFileName, docFileName);
        long size = messageObject.getSize();
        if (size <= 0 && !TextUtils.isEmpty(localPath)) {
            size = new File(localPath).length();
        }
        if (size > 0) {
            addRow(audioRows, R.string.OEDetailsFileSize, AndroidUtilities.formatFileSize(size));
        }
        addRow(audioRows, R.string.OEDetailsMimeType, messageObject.getMimeType());

        String codecDisplay = buildCodecDisplay(probe.codec, firstNonEmpty(docVideoCodec, probe.videoCodec));
        addRow(audioRows, R.string.OEPlayerDetailsCodec, codecDisplay);

        if (probe.audioBitRate > 0) {
            String br = LocaleController.formatString(R.string.OEDetailsBitrateValue, (int) Math.round(probe.audioBitRate / 1000.0));
            addRow(audioRows, R.string.OEDetailsBitrate, probe.audioBitRateEstimated ? "~" + br : br);
        } else if (probe.videoBitRate > 0) {
            String br = LocaleController.formatString(R.string.OEDetailsBitrateValue, (int) Math.round(probe.videoBitRate / 1000.0));
            addRow(audioRows, R.string.OEDetailsBitrate, probe.videoBitRateEstimated ? "~" + br : br);
        }

        if (probe.sampleRate > 0) {
            addRow(audioRows, R.string.OEPlayerDetailsSampleRate, formatSampleRate(probe.sampleRate));
        }
        if (probe.channels > 0) {
            addRow(audioRows, R.string.OEPlayerDetailsChannels, formatChannels(probe.channels));
        }

        int resW = probe.width > 0 ? probe.width : docWidth;
        int resH = probe.height > 0 ? probe.height : docHeight;
        if (resW > 0 && resH > 0) {
            addRow(audioRows, R.string.OEDetailsResolution, resW + "x" + resH);
        }
        if (probe.frameRate > 0f) {
            DecimalFormat df = new DecimalFormat("0.##", DecimalFormatSymbols.getInstance(Locale.US));
            addRow(audioRows, R.string.OEPlayerDetailsFrameRate, df.format(probe.frameRate) + " fps");
        }
        addRow(audioRows, R.string.OEDetailsFilePath, localPath);
        appendSection(R.string.OEPlayerDetailsSectionAudio, audioRows);

        ArrayList<Entry> tgRows = new ArrayList<>();
        long dialogId = messageObject.getDialogId();
        String sourceName = dialogId != 0 ? trimOrNull(DialogObject.getName(account, dialogId)) : null;
        addRow(tgRows, R.string.OEPlayerDetailsSource, sourceName);

        String senderName = resolveSenderName(messageObject, account);
        if (!TextUtils.isEmpty(senderName) && !TextUtils.equals(senderName, sourceName)) {
            addRow(tgRows, R.string.OEPlayerDetailsSender, senderName);
        }
        if (messageObject.messageOwner != null) {
            if (messageObject.messageOwner.date > 0) {
                addRow(tgRows, R.string.OEDetailsDate, formatDateTime(messageObject.messageOwner.date));
            }
            if (messageObject.messageOwner.fwd_from != null && messageObject.messageOwner.fwd_from.date > 0
                    && messageObject.messageOwner.fwd_from.date != messageObject.messageOwner.date) {
                addRow(tgRows, R.string.OEDetailsForwardedDate, formatDateTime(messageObject.messageOwner.fwd_from.date));
            }
        }
        if (doc != null && doc.dc_id > 0) {
            addRow(tgRows, R.string.OEDetailsDatacenter, String.format(Locale.ROOT, "DC%d, %s", doc.dc_id, DatacenterActivity.getDCLocation(doc.dc_id)));
        }
        if (doc != null && doc.id != 0) {
            addRow(tgRows, R.string.OEPlayerDetailsDocumentId, String.valueOf(doc.id));
        }
        if (messageObject.getId() > 0) {
            addRow(tgRows, R.string.OEPlayerDetailsMessageId, String.valueOf(messageObject.getId()));
        }
        if (dialogId != 0) {
            addRow(tgRows, R.string.OEPlayerDetailsDialogId, String.valueOf(dialogId));
        }
        if (!TextUtils.isEmpty(messageObject.caption)) {
            addRow(tgRows, R.string.OEPlayerDetailsCaption, messageObject.caption.toString().trim());
        }
        appendSection(R.string.OEPlayerDetailsSectionTelegram, tgRows);

        adapter.notifyDataSetChanged();
    }

    private void appendSection(int titleRes, ArrayList<Entry> rows) {
        if (rows.isEmpty()) {
            return;
        }
        entries.add(new Entry(TYPE_SECTION, getString(titleRes), null));
        entries.addAll(rows);
    }

    private static void addRow(ArrayList<Entry> rows, int labelRes, String value) {
        if (!TextUtils.isEmpty(value)) {
            rows.add(new Entry(TYPE_ROW, getString(labelRes), value));
        }
    }

    private static String trimOrNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private static String firstNonEmpty(String... values) {
        for (String v : values) {
            String t = trimOrNull(v);
            if (t != null) {
                return t;
            }
        }
        return null;
    }

    private static String formatPair(String value, String total) {
        String v = trimOrNull(value);
        if (v == null) {
            return null;
        }
        String t = trimOrNull(total);
        if (t != null && !v.contains("/")) {
            return v + " / " + t;
        }
        return v;
    }

    private static String formatDateTime(int date) {
        long time = date * 1000L;
        return LocaleController.formatString("formatDateAtTime", R.string.formatDateAtTime,
                LocaleController.getInstance().getFormatterYear().format(new Date(time)),
                LocaleController.getInstance().getFormatterDayWithSeconds().format(new Date(time)));
    }

    private static String formatSampleRate(int hz) {
        if (hz % 1000 == 0) {
            return (hz / 1000) + " kHz";
        }
        DecimalFormat df = new DecimalFormat("0.#", DecimalFormatSymbols.getInstance(Locale.US));
        return df.format(hz / 1000.0) + " kHz (" + hz + " Hz)";
    }

    private static String formatChannels(int count) {
        if (count == 1) {
            return getString(R.string.OEPlayerDetailsMono) + " (1)";
        }
        if (count == 2) {
            return getString(R.string.OEPlayerDetailsStereo) + " (2)";
        }
        return String.valueOf(count);
    }

    private static String formatAudioCodec(String mime) {
        if (TextUtils.isEmpty(mime)) {
            return null;
        }
        String m = mime.toLowerCase(Locale.US);
        switch (m) {
            case "audio/mpeg":
                return "MP3";
            case "audio/mp4a-latm":
                return "AAC";
            case "audio/opus":
                return "Opus";
            case "audio/vorbis":
                return "Vorbis";
            case "audio/flac":
                return "FLAC";
            case "audio/alac":
                return "ALAC";
            case "audio/raw":
                return "PCM";
            default:
                return mime;
        }
    }

    private static String buildCodecDisplay(String audioMime, String videoCodec) {
        String a = formatAudioCodec(audioMime);
        String v = trimOrNull(videoCodec);
        if (a != null && v != null) {
            return v + " / " + a;
        }
        return firstNonEmpty(a, v);
    }

    private static String resolveSenderName(MessageObject mo, int account) {
        if (mo.messageOwner == null) {
            return null;
        }
        if (mo.messageOwner.from_id != null) {
            TLRPC.Peer from = mo.messageOwner.from_id;
            if (from.user_id != 0) {
                TLRPC.User user = MessagesController.getInstance(account).getUser(from.user_id);
                if (user != null) {
                    String name = UserObject.getUserName(user);
                    String username = UserObject.getPublicUsername(user);
                    return !TextUtils.isEmpty(username) ? name + " (@" + username + ")" : name;
                }
            } else if (from.channel_id != 0 || from.chat_id != 0) {
                long chatId = from.channel_id != 0 ? from.channel_id : from.chat_id;
                TLRPC.Chat chat = MessagesController.getInstance(account).getChat(chatId);
                if (chat != null) {
                    return chat.title;
                }
            }
        }
        return trimOrNull(mo.messageOwner.post_author);
    }

    private void probeFileAsync(String path) {
        Utilities.globalQueue.postRunnable(() -> {
            if (dismissed) {
                return;
            }
            ProbeResult res = new ProbeResult();
            MediaExtractor extractor = new MediaExtractor();
            try {
                extractor.setDataSource(path);
                for (int i = 0; i < extractor.getTrackCount(); i++) {
                    MediaFormat format = extractor.getTrackFormat(i);
                    String mime = format.getString(MediaFormat.KEY_MIME);
                    if (mime == null) {
                        continue;
                    }
                    if (mime.startsWith("audio/")) {
                        if (res.codec == null) {
                            res.codec = mime;
                        }
                        if (res.sampleRate == 0 && format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            res.sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                        }
                        if (res.channels == 0 && format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            res.channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                        }
                        if (res.audioBitRate == 0) {
                            if (format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                                res.audioBitRate = format.getInteger(MediaFormat.KEY_BIT_RATE);
                            } else if (format.containsKey("max-bitrate")) {
                                res.audioBitRate = format.getInteger("max-bitrate");
                            }
                        }
                    } else if (mime.startsWith("video/")) {
                        if (res.videoCodec == null) {
                            res.videoCodec = mime;
                        }
                        if (res.width == 0 && format.containsKey(MediaFormat.KEY_WIDTH)) {
                            res.width = format.getInteger(MediaFormat.KEY_WIDTH);
                        }
                        if (res.height == 0 && format.containsKey(MediaFormat.KEY_HEIGHT)) {
                            res.height = format.getInteger(MediaFormat.KEY_HEIGHT);
                        }
                        if (res.frameRate == 0f && format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                            try {
                                res.frameRate = format.getFloat(MediaFormat.KEY_FRAME_RATE);
                            } catch (ClassCastException e) {
                                res.frameRate = format.getInteger(MediaFormat.KEY_FRAME_RATE);
                            }
                        }
                        if (res.videoBitRate == 0) {
                            if (format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                                res.videoBitRate = format.getInteger(MediaFormat.KEY_BIT_RATE);
                            } else if (format.containsKey("max-bitrate")) {
                                res.videoBitRate = format.getInteger("max-bitrate");
                            }
                        }
                    }
                }
            } catch (Exception e) {
                FileLog.e(e);
            } finally {
                try {
                    extractor.release();
                } catch (Exception ignore) {
                }
            }

            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            boolean hasVideo = false;
            long durationMs = 0;
            try {
                retriever.setDataSource(path);
                res.title = trimOrNull(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE));
                res.artist = trimOrNull(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST));
                res.album = trimOrNull(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM));
                res.albumArtist = trimOrNull(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST));
                res.genre = trimOrNull(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE));
                res.year = cleanYear(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR));
                res.trackNumber = trimOrNull(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER));
                res.discNumber = trimOrNull(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER));
                res.composer = trimOrNull(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_COMPOSER));

                hasVideo = "yes".equals(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO));
                String hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO);
                durationMs = Utilities.parseLong(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                if (durationMs == Long.MAX_VALUE || durationMs < 0) {
                    durationMs = 0;
                }
                if (res.audioBitRate == 0 && !hasVideo && "yes".equals(hasAudio)) {
                    long br = Utilities.parseLong(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE));
                    if (br > 0 && br < Long.MAX_VALUE) {
                        res.audioBitRate = br;
                    }
                }
                if (res.sampleRate == 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    long sr = Utilities.parseLong(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE));
                    if (sr > 0 && sr < Integer.MAX_VALUE) {
                        res.sampleRate = (int) sr;
                    }
                }
            } catch (Exception e) {
                FileLog.e(e);
            } finally {
                try {
                    retriever.release();
                } catch (Exception ignore) {
                }
            }

            if (durationMs <= 0 && messageObject.getDuration() > 0) {
                durationMs = Math.round(messageObject.getDuration() * 1000.0);
            }
            if (durationMs > 0) {
                long fileSize = new File(path).length();
                if (fileSize > 0) {
                    long estimated = (long) ((fileSize * 8.0) / (durationMs / 1000.0));
                    if (res.audioBitRate == 0 && !hasVideo) {
                        res.audioBitRate = estimated;
                        res.audioBitRateEstimated = true;
                    } else if (res.videoBitRate == 0 && hasVideo) {
                        res.videoBitRate = estimated;
                        res.videoBitRateEstimated = true;
                    }
                }
            }

            AndroidUtilities.runOnUIThread(() -> {
                if (dismissed) {
                    return;
                }
                probe.title = res.title;
                probe.artist = res.artist;
                probe.album = res.album;
                probe.albumArtist = res.albumArtist;
                probe.genre = res.genre;
                probe.year = res.year;
                probe.trackNumber = res.trackNumber;
                probe.discNumber = res.discNumber;
                probe.composer = res.composer;
                probe.codec = res.codec;
                probe.videoCodec = res.videoCodec;
                probe.audioBitRate = res.audioBitRate;
                probe.audioBitRateEstimated = res.audioBitRateEstimated;
                probe.videoBitRate = res.videoBitRate;
                probe.videoBitRateEstimated = res.videoBitRateEstimated;
                probe.sampleRate = res.sampleRate;
                probe.channels = res.channels;
                probe.width = res.width;
                probe.height = res.height;
                probe.frameRate = res.frameRate;
                rebuildEntries();
            });
        });
    }

    private static String cleanYear(String raw) {
        String s = trimOrNull(raw);
        if (s == null || "0".equals(s)) {
            return null;
        }
        return s;
    }

    private class Adapter extends RecyclerListView.SelectionAdapter {

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return holder.getItemViewType() == TYPE_ROW;
        }

        @Override
        public int getItemViewType(int position) {
            return entries.get(position).type;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context context = parent.getContext();
            if (viewType == TYPE_SECTION) {
                TextView header = new TextView(context);
                header.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
                header.setTypeface(AndroidUtilities.bold());
                header.setTextColor(colors.primary);
                header.setPadding(dp(8), dp(14), dp(8), dp(6));
                header.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                return new RecyclerListView.Holder(header);
            }
            DetailRow row = new DetailRow(context);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(3);
            lp.bottomMargin = dp(3);
            row.setLayoutParams(lp);
            return new RecyclerListView.Holder(row);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            Entry e = entries.get(position);
            if (holder.getItemViewType() == TYPE_SECTION) {
                ((TextView) holder.itemView).setText(e.label);
            } else {
                ((DetailRow) holder.itemView).bind(e.label, e.value);
            }
        }

        @Override
        public int getItemCount() {
            return entries.size();
        }
    }

    private class DetailRow extends LinearLayout {

        private final TextView labelView;
        private final TextView valueView;

        DetailRow(Context context) {
            super(context);
            setOrientation(VERTICAL);
            setPadding(dp(16), dp(11), dp(16), dp(12));
            setBackground(Theme.createSimpleSelectorRoundRectDrawable(
                    dp(16),
                    colors.surfaceContainer,
                    ColorUtils.setAlphaComponent(colors.onSurface, 20)
            ));

            labelView = new TextView(context);
            labelView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            labelView.setTypeface(AndroidUtilities.bold());
            labelView.setTextColor(colors.onSurfaceVariant);
            addView(labelView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            valueView = new TextView(context);
            valueView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            valueView.setTextColor(colors.onSurface);
            addView(valueView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        }

        void bind(String label, String value) {
            labelView.setText(label);
            valueView.setText(value);
        }
    }
}
