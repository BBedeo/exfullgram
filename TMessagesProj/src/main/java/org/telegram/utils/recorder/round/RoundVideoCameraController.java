package org.telegram.utils.recorder.round;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.TotalCaptureResult;
import android.hardware.camera2.CameraConstrainedHighSpeedCaptureSession;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Range;
import android.util.Size;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

final class RoundVideoCameraController {

    interface Callback {
        void onConfigured(@NonNull CameraInfo info, boolean cameraSwitch);

        void onRecordingStarted();

        void onCameraSwitchStarted(@NonNull RoundVideoSession.CameraFacing facing);

        void onCameraSwitchFirstFrame();

        void onRecordingStopped();

        /** The active segment cannot continue, but the samples written so far stay valid. */
        void onSegmentInterrupted(@NonNull Exception error);

        void onError(@NonNull Exception error);

        default void onLiveFpsUpdated(int fps) {}

        default void onAmplitude(double amplitude) {}
    }

    static final class CameraInfo {
        final String cameraId;
        final RoundVideoSession.CameraFacing facing;
        final RoundVideoSession.CameraResolution cameraResolution;
        final RoundVideoSession.FrameRate frameRate;
        final Size previewSize;
        final Size recordingSize;
        final float minimumZoomRatio;
        final float maximumZoomRatio;
        final boolean ultrawideAvailable;
        final boolean torchAvailable;

        CameraInfo(
                @Nullable String cameraId,
                RoundVideoSession.CameraFacing facing,
                RoundVideoSession.CameraResolution cameraResolution,
                RoundVideoSession.FrameRate frameRate,
                Size previewSize,
                Size recordingSize,
                float minimumZoomRatio,
                float maximumZoomRatio,
                boolean ultrawideAvailable,
                boolean torchAvailable
        ) {
            this.cameraId = cameraId;
            this.facing = facing;
            this.cameraResolution = cameraResolution;
            this.frameRate = frameRate;
            this.previewSize = previewSize;
            this.recordingSize = recordingSize;
            this.minimumZoomRatio = minimumZoomRatio;
            this.maximumZoomRatio = maximumZoomRatio;
            this.ultrawideAvailable = ultrawideAvailable;
            this.torchAvailable = torchAvailable;
        }
    }

    private static final class CameraSelection {
        final String id;
        final RoundVideoSession.CameraFacing facing;
        final CameraCharacteristics characteristics;
        final Size previewSize;
        final Size recordingSize;
        final int sourceCropSize;
        final RoundVideoSession.CameraResolution cameraResolution;
        final RoundVideoSession.FrameRate frameRate;
        final Range<Integer> fpsRange;
        final OutputPair regularFallbackPair;
        final float minimumZoomRatio;
        final float maximumZoomRatio;
        final boolean ultrawideAvailable;
        final boolean highSpeed;
        final int frameDivisor;

        CameraSelection(
                String id,
                RoundVideoSession.CameraFacing facing,
                CameraCharacteristics characteristics,
                Size previewSize,
                Size recordingSize,
                int sourceCropSize,
                RoundVideoSession.CameraResolution cameraResolution,
                RoundVideoSession.FrameRate frameRate,
                Range<Integer> fpsRange,
                OutputPair regularFallbackPair,
                float minimumZoomRatio,
                float maximumZoomRatio,
                boolean ultrawideAvailable,
                boolean highSpeed,
                int frameDivisor
        ) {
            this.id = id;
            this.facing = facing;
            this.characteristics = characteristics;
            this.previewSize = previewSize;
            this.recordingSize = recordingSize;
            this.sourceCropSize = sourceCropSize;
            this.cameraResolution = cameraResolution;
            this.frameRate = frameRate;
            this.fpsRange = fpsRange;
            this.regularFallbackPair = regularFallbackPair;
            this.minimumZoomRatio = minimumZoomRatio;
            this.maximumZoomRatio = maximumZoomRatio;
            this.ultrawideAvailable = ultrawideAvailable;
            this.highSpeed = highSpeed;
            this.frameDivisor = Math.max(1, frameDivisor);
        }
    }

    private static final int PREVIEW_SHORT_SIDE = 720;
    private static final int MAXIMUM_SOURCE_SHORT_SIDE = 1088;
    private static final int MAXIMUM_SOURCE_LONG_SIDE = 1920;
    private static final int MAXIMUM_CROP_OVERSIZE_PERCENT = 15;
    private static final float MAXIMUM_UI_ZOOM_RATIO = 8f;
    private static final long FRAME_METRICS_PERIOD_NS = 5_000_000_000L;
    private static final long FRAME_GAP_WARNING_NS = 50_000_000L;
    private static final long FRAME_GAP_SEVERE_NS = 100_000_000L;
    private static final int TORCH_VERIFICATION_RETRY_FRAME = 3;
    private static final int TORCH_VERIFICATION_FAILURE_FRAME = 6;
    private static final long COMMON_START_TIMEOUT_MS = 3_000L;

    private final Context context;
    private final CameraManager cameraManager;
    private final TextureView previewView;
    private final RoundVideoSession.OutputResolution outputResolution;
    private final int outputSize;
    private final int videoBitrate;
    private final RoundVideoSession.CameraResolution requestedCameraResolution;
    private final RoundVideoSession.FrameRate requestedFrameRate;
    private final boolean compositionEnabled;
    private final RoundVideoDiagnostics diagnostics;
    private final Callback callback;
    private final Rect zoomCropRect = new Rect();

    private HandlerThread cameraThread;
    private Handler cameraHandler;
    private String cameraId;
    private CameraCharacteristics characteristics;
    private Size previewSize;
    private volatile Size recordingSize;
    private volatile int sourceCropSize;
    private Surface previewSurface;
    private Surface recordingSurface;
    private Surface secondaryRecordingSurface;
    private RoundVideoGlProcessor glProcessor;
    private RoundVideoCodecRecorder recorder;
    private RoundVideoCodecRecorder commonStartRecorder;
    private CameraDevice cameraDevice;
    private CameraCaptureSession captureSession;
    private CameraCaptureSession warmCaptureSession;
    private CaptureRequest.Builder repeatingBuilder;
    private CaptureRequest.Builder warmRepeatingBuilder;
    private RoundVideoMp4Writer writer;
    private volatile RoundVideoSession.CameraFacing requestedFacing;
    private RoundVideoSession.CameraFacing activeFacing;
    private RoundVideoSession.CameraFacing selectedFacing;
    private RoundVideoSession.CameraResolution activeCameraResolution;
    private RoundVideoSession.FrameRate activeFrameRate;
    private Range<Integer> activeFpsRange;
    private OutputPair regularFallbackPair;
    private long timelineOffsetUs;
    private volatile float zoomProgress;
    private volatile float requestedZoomRatio = 1f;
    private float minimumZoomRatio = 1f;
    private float maximumZoomRatio = 1f;
    private boolean ultrawideAvailable;
    private String backMainCameraId;
    private String backUltrawideCameraId;
    private float backMainMinZoomRatio = 1f;
    private float backMainMaxZoomRatio = 1f;
    private boolean usingSeparateUltrawide;
    private Boolean pendingBackUltrawideTarget;
    private boolean overrideCameraSelection;
    private boolean torchEnabled;
    private boolean torchVerificationPending;
    private int torchVerificationFrames;
    private int torchVerificationRetries;
    private int requestGeneration;
    private int torchVerificationGeneration;
    private volatile boolean active;
    private boolean opening;
    private boolean switchingCamera;
    private boolean reopenAfterCameraClose;
    private boolean notifySwitchCompletion;
    private volatile boolean awaitingSwitchPreviewFrame;
    private volatile boolean stopping;
    private volatile boolean previewTransformEnabled;
    private boolean frontConfigurationLogged;
    private boolean backConfigurationLogged;
    private boolean frameRateFallbackAttempted;
    private boolean frameRatePolicyResolved;
    private RoundVideoSession.FrameRate pipelineFrameRate;
    private boolean activeHighSpeed;
    private int activeFrameDivisor = 1;
    private boolean force30Fps;
    private boolean forceMax60Fps;
    private int encoderFrameRate;
    private CameraSelection frontSelection;
    private CameraSelection backSelection;
    private boolean warmSwitchSupported;
    private boolean warmSwitchDisabled;
    private boolean dualActiveMode;
    private boolean glPreviewEnabled;
    private boolean activeDualSessionConfigured;
    private boolean warmDualSessionConfigured;
    private boolean activeInputSecondary;
    private boolean warmCameraOpening;
    private CameraDevice warmCameraDevice;
    private CameraDevice closingStandbyDevice;
    private CameraDevice warmRecoveryActiveDevice;
    private CameraDevice warmRecoveryStandbyDevice;
    private CameraSelection warmCameraSelection;
    private RoundVideoSession.CameraFacing pendingWarmSwitchFacing;
    private boolean retryCaptureSessionAfterStandbyClose;
    private boolean warmSwitchRecoveryPending;
    private long warmCameraOpenRequestedNs;
    private long cameraCloseRequestedNs;
    private long switchSelectionStartedNs;
    private boolean lastSwitchUsedWarmDevice;
    private long segmentStartedNs;
    private long cameraOpenRequestedNs;
    private long captureSessionRequestedNs;
    private long cameraSwitchStartedNs;
    private long previewFpsStartedNs;
    private long previewFrames;
    private long previewLastCallbackNs;
    private long previewLastTimestampNs;
    private long previewIntervalCount;
    private long previewIntervalTotalNs;
    private double previewIntervalSquaredTotalNs;
    private long previewIntervalMinimumNs;
    private long previewIntervalMaximumNs;
    private long previewGapsOver50Ms;
    private long previewGapsOver100Ms;
    private long previewTimestampFrames;
    private long previewTimestampFirstNs;
    private long previewTimestampLastNs;
    private long previewTimestampNonMonotonic;
    private long captureFpsFirstTimestampNs;
    private long captureFpsLastTimestampNs;
    private long captureFrames;
    private long captureLastCallbackNs;
    private long captureSensorIntervalCount;
    private long captureSensorIntervalTotalNs;
    private double captureSensorIntervalSquaredTotalNs;
    private long captureSensorIntervalMinimumNs;
    private long captureSensorIntervalMaximumNs;
    private long captureSensorGapsOver50Ms;
    private long captureSensorGapsOver100Ms;
    private long captureCallbackIntervalCount;
    private long captureCallbackIntervalTotalNs;
    private long captureCallbackIntervalMaximumNs;

    private final View.OnLayoutChangeListener layoutChangeListener = (
            view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom
    ) -> updatePreviewTransform();

    private final Runnable commonStartTimeoutRunnable = () -> {
        RoundVideoCodecRecorder pendingRecorder = commonStartRecorder;
        if (!active || stopping || pendingRecorder == null || recorder != pendingRecorder) return;
        commonStartRecorder = null;
        reportError(new IllegalStateException(
                "Timed out waiting for synchronized audio and video start"
        ));
    };

    RoundVideoCameraController(
            @NonNull Context context,
            @NonNull TextureView previewView,
            @NonNull RoundVideoSession.OutputResolution outputResolution,
            int videoBitrate,
            @NonNull RoundVideoSession.CameraResolution cameraResolution,
            @NonNull RoundVideoSession.FrameRate frameRate,
            boolean compositionEnabled,
            @NonNull RoundVideoDiagnostics diagnostics,
            @NonNull Callback callback
    ) {
        this.context = context.getApplicationContext();
        this.cameraManager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
        this.previewView = previewView;
        this.outputResolution = outputResolution;
        this.outputSize = outputResolution.getSize();
        this.videoBitrate = videoBitrate;
        this.requestedCameraResolution = cameraResolution;
        this.requestedFrameRate = frameRate;
        this.compositionEnabled = compositionEnabled;
        this.diagnostics = diagnostics;
        this.callback = callback;
        previewView.addOnLayoutChangeListener(layoutChangeListener);
    }

    void startSegment(
            @NonNull RoundVideoMp4Writer writer,
            long timelineOffsetUs,
            @NonNull RoundVideoSession.CameraFacing facing
    ) {
        ensureThread();
        this.writer = writer;
        this.timelineOffsetUs = timelineOffsetUs;
        requestedFacing = facing;
        active = true;
        stopping = false;
        frameRateFallbackAttempted = false;
        commonStartRecorder = null;
        previewTransformEnabled = true;
        segmentStartedNs = SystemClock.elapsedRealtimeNanos();
        resetPreviewFrameMetrics();
        resetCaptureFpsMeasurement();
        diagnostics.log("camera segment start: facing=" + facing
                + ", timelineOffsetUs=" + timelineOffsetUs
                + ", textureAvailable=" + previewView.isAvailable());
        previewView.setSurfaceTextureListener(previewListener);
        maybeOpenCamera();
    }

    boolean setCameraFacing(@NonNull RoundVideoSession.CameraFacing facing) {
        requestedFacing = facing;
        Handler handler = cameraHandler;
        if (!active || handler == null) return false;
        handler.post(() -> switchCameraIfNeeded(facing));
        return true;
    }

    boolean setZoom(float progress) {
        zoomProgress = clamp(progress, 0f, 1f);
        requestedZoomRatio = 1f + zoomProgress * (maximumZoomRatio - 1f);
        Handler handler = cameraHandler;
        if (!active || handler == null) return false;
        handler.removeCallbacks(applyZoomRunnable);
        handler.post(applyZoomRunnable);
        return true;
    }

    boolean setZoomRatio(float ratio) {
        float minZoom = ultrawideAvailable && backMainMinZoomRatio >= 0.95f ? 0.5f : minimumZoomRatio;
        float maxZoom = Math.max(maximumZoomRatio, usingSeparateUltrawide ? backMainMaxZoomRatio : 1f);
        requestedZoomRatio = clamp(ratio, minZoom, maxZoom);
        zoomProgress = maxZoom <= 1f
                ? 0f
                : clamp((requestedZoomRatio - 1f) / (maxZoom - 1f), 0f, 1f);
        Handler handler = cameraHandler;
        if (!active || handler == null) return false;
        handler.removeCallbacks(applyZoomRunnable);
        handler.post(() -> handleBackUltrawideOrZoom(requestedZoomRatio));
        return true;
    }

    private void handleBackUltrawideOrZoom(float ratio) {
        if (!active || stopping) return;
        if (activeFacing == RoundVideoSession.CameraFacing.BACK
                && backUltrawideCameraId != null
                && backMainMinZoomRatio >= 0.95f) {
            boolean wantUltrawide = ratio < 0.95f;
            if (wantUltrawide != usingSeparateUltrawide) {
                switchBackUltrawideCamera(wantUltrawide);
                return;
            }
        }
        applyZoomUpdate();
    }

    boolean setTorchEnabled(boolean enabled) {
        Handler handler = cameraHandler;
        if (!active || handler == null) return false;
        handler.post(() -> {
            torchEnabled = enabled;
            torchVerificationPending = isTorchAvailable();
            torchVerificationFrames = 0;
            torchVerificationRetries = 0;
            diagnostics.log("torch requested: enabled=" + enabled
                    + ", available=" + isTorchAvailable()
                    + ", cameraId=" + cameraId
                    + ", facing=" + activeFacing);
            applyRepeatingRequest();
        });
        return true;
    }

    boolean stopSegment() {
        Handler handler = cameraHandler;
        if (!active || stopping || handler == null) return false;
        stopping = true;
        previewTransformEnabled = false;
        diagnostics.log("camera segment stop requested");
        handler.post(() -> {
            active = false;
            cancelCommonStartWait();
            if (recorder != null) {
                long stopPresentationTimeUs = recorder.requestStop();
                if (glProcessor != null && stopPresentationTimeUs != Long.MAX_VALUE) {
                    glProcessor.stopRecordingAt(stopPresentationTimeUs);
                }
            }
            closeCameraAndSurfaces();
            if (recorder != null) {
                recorder.stop();
                recorder = null;
            }
            stopping = false;
            callback.onRecordingStopped();
        });
        return true;
    }

    void release() {
        active = false;
        previewView.setSurfaceTextureListener(null);
        previewView.removeOnLayoutChangeListener(layoutChangeListener);
        Handler handler = cameraHandler;
        HandlerThread thread = cameraThread;
        cameraHandler = null;
        cameraThread = null;
        if (handler == null || thread == null) return;
        handler.post(() -> {
            cancelCommonStartWait();
            if (recorder != null) {
                long stopPresentationTimeUs = recorder.requestStop();
                if (glProcessor != null && stopPresentationTimeUs != Long.MAX_VALUE) {
                    glProcessor.stopRecordingAt(stopPresentationTimeUs);
                }
            }
            closeCameraAndSurfaces();
            if (recorder != null) {
                recorder.stop();
                recorder = null;
            }
            thread.quitSafely();
        });
    }

    private void ensureThread() {
        if (cameraThread != null) return;
        cameraThread = new HandlerThread("RoundVideoCamera2");
        cameraThread.start();
        cameraHandler = new Handler(cameraThread.getLooper());
    }

    private final Runnable applyZoomRunnable = this::applyZoomUpdate;

    private final TextureView.SurfaceTextureListener previewListener =
            new TextureView.SurfaceTextureListener() {
                @Override
                public void onSurfaceTextureAvailable(
                        @NonNull SurfaceTexture surfaceTexture,
                        int width,
                        int height
                ) {
                    diagnostics.log("preview surface available: view=" + width + "x" + height);
                    maybeOpenCamera();
                }

                @Override
                public void onSurfaceTextureSizeChanged(
                        @NonNull SurfaceTexture surfaceTexture,
                        int width,
                        int height
                ) {
                    diagnostics.log("preview surface size changed: view=" + width + "x" + height);
                    updatePreviewTransform();
                }

                @Override
                public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture surfaceTexture) {
                    diagnostics.log("preview surface destroyed: active=" + active);
                    if (active) {
                        reportError(new IllegalStateException("Preview SurfaceTexture was destroyed"));
                    }
                    return true;
                }

                @Override
                public void onSurfaceTextureUpdated(@NonNull SurfaceTexture surfaceTexture) {
                    if (awaitingSwitchPreviewFrame) {
                        awaitingSwitchPreviewFrame = false;
                        diagnostics.log("camera switch first preview frame: path="
                                + (dualActiveMode ? "DUAL_ACTIVE"
                                : lastSwitchUsedWarmDevice ? "WARM_DEVICE" : "SEQUENTIAL")
                                + ", totalElapsedMs=" + elapsedMs(cameraSwitchStartedNs));
                        callback.onCameraSwitchFirstFrame();
                    }
                    long now = SystemClock.elapsedRealtimeNanos();
                    long timestampNs = surfaceTexture.getTimestamp();
                    if (previewFpsStartedNs == 0L) {
                        previewFpsStartedNs = now;
                        diagnostics.log("preview frame delivery started: thread="
                                + Thread.currentThread().getName()
                                + ", view=" + previewView.getWidth() + "x" + previewView.getHeight()
                                + ", buffer=" + previewSize
                                + ", attached=" + previewView.isAttachedToWindow()
                                + ", shown=" + previewView.isShown()
                                + ", alpha=" + previewView.getAlpha()
                                + ", hardwareAccelerated=" + previewView.isHardwareAccelerated()
                                + ", displayRefreshRate=" + (previewView.getDisplay() == null
                                ? "unknown" : previewView.getDisplay().getRefreshRate()));
                    }
                    if (previewLastCallbackNs != 0L) {
                        recordPreviewInterval(now - previewLastCallbackNs);
                    }
                    previewLastCallbackNs = now;
                    if (timestampNs > previewLastTimestampNs) {
                        if (previewTimestampFirstNs == 0L) previewTimestampFirstNs = timestampNs;
                        previewTimestampLastNs = timestampNs;
                        previewTimestampFrames++;
                    } else if (previewLastTimestampNs != 0L) {
                        previewTimestampNonMonotonic++;
                    }
                    previewLastTimestampNs = timestampNs;
                    previewFrames++;
                    long elapsedNs = now - previewFpsStartedNs;
                    if (elapsedNs >= FRAME_METRICS_PERIOD_NS) {
                        logPreviewFrameMetrics(now, elapsedNs);
                    }
                }
            };

    private void maybeOpenCamera() {
        Handler handler = cameraHandler;
        if (!active || handler == null || !previewView.isAvailable()) return;
        handler.post(this::openCameraIfReady);
    }

    @SuppressLint("MissingPermission")
    private void openCameraIfReady() {
        if (!active || opening || cameraDevice != null) return;
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED) {
            reportError(new SecurityException("Camera permission is not granted"));
            return;
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            reportError(new SecurityException("Audio recording permission is not granted"));
            return;
        }
        try {
            switchSelectionStartedNs = SystemClock.elapsedRealtimeNanos();
            if (overrideCameraSelection) {
                overrideCameraSelection = false;
            } else {
                selectCameraAndSizes(requestedFacing);
            }
            long selectionElapsedMs = elapsedMs(switchSelectionStartedNs);
            if (cameraDevice == null && recorder == null) {
                prepareWarmSwitchSupport();
            }
            SurfaceTexture previewTexture = previewView.getSurfaceTexture();
            if (previewTexture == null) return;
            if (shouldUseGlPreview()) {
                int glPreviewSize = Math.max(
                        1,
                        Math.min(
                                PREVIEW_SHORT_SIDE,
                                Math.min(previewView.getWidth(), previewView.getHeight())
                        )
                );
                previewTexture.setDefaultBufferSize(
                        glPreviewSize,
                        glPreviewSize
                );
            } else {
                previewTexture.setDefaultBufferSize(previewSize.getWidth(), previewSize.getHeight());
            }
            if (previewSurface == null) previewSurface = new Surface(previewTexture);
            if (recorder == null) {
                createRecordingPipelineWithFallback(previewTexture);
            } else if (glProcessor != null) {
                glProcessor.updateInputConfiguration(
                        recordingSize,
                        sourceCropSize,
                        isCameraTimestampRealtime()
                );
                if (!dualActiveMode && activeInputSecondary) {
                    activeInputSecondary = false;
                    glProcessor.setSecondaryInputActive(false);
                }
                recordingSurface = glProcessor.getCameraSurface();
                secondaryRecordingSurface = dualActiveMode
                        ? glProcessor.getSecondaryCameraSurface()
                        : null;
            }
            openInitialWarmCameraIfNeeded();
            opening = true;
            cameraOpenRequestedNs = SystemClock.elapsedRealtimeNanos();
            diagnostics.log("camera open requested: id=" + cameraId
                    + ", preview=" + previewSize
                    + ", recording=" + recordingSize
                    + ", crop=" + sourceCropSize
                    + ", selectionElapsedMs=" + selectionElapsedMs
                    + ", dualActive=" + dualActiveMode);
            cameraManager.openCamera(cameraId, deviceCallback, cameraHandler);
        } catch (Exception e) {
            opening = false;
            reportError(e);
        }
    }

    private boolean shouldUseGlPreview() {
        return dualActiveMode
                || activeHighSpeed
                || (frontSelection != null && frontSelection.highSpeed)
                || (backSelection != null && backSelection.highSpeed);
    }

    private void createRecordingPipeline() throws IOException {
        glPreviewEnabled = shouldUseGlPreview();
        pipelineFrameRate = activeFrameRate;
        int targetEncoderFps = encoderFrameRate > 0 ? encoderFrameRate : resolveMaxSessionEncoderFps();
        encoderFrameRate = targetEncoderFps;
        // Later segments keep the first segment's encoder configuration: a different frame rate
        // can change the SPS, which cannot be appended to the same MP4 track.
        recorder = new RoundVideoCodecRecorder(
                writer,
                timelineOffsetUs,
                outputSize,
                videoBitrate,
                targetEncoderFps,
                diagnostics,
                callback::onError,
                callback::onSegmentInterrupted
        );
        recorder.setAmplitudeListener(callback::onAmplitude);
        Surface encoderSurface = recorder.prepare();
        glProcessor = new RoundVideoGlProcessor(
                recordingSize,
                encoderSurface,
                glPreviewEnabled ? previewSurface : null,
                dualActiveMode,
                outputSize,
                sourceCropSize,
                isCameraTimestampRealtime(),
                compositionEnabled,
                diagnostics,
                0,
                recorder,
                callback::onError
        );
        glProcessor.setTargetOutputFps(recorder.getVideoFrameRate());
        glProcessor.setLiveFpsListener(callback::onLiveFpsUpdated);
        glProcessor.setFirstFrameListener(() -> {
            Handler handler = cameraHandler;
            if (handler != null) handler.post(this::startRecordingAfterFirstFrame);
        });
        recordingSurface = glProcessor.start();
        if (dualActiveMode) {
            CameraSelection secondarySelection = selectionForFacing(
                    selectedFacing == RoundVideoSession.CameraFacing.FRONT
                            ? RoundVideoSession.CameraFacing.BACK
                            : RoundVideoSession.CameraFacing.FRONT
            );
            if (secondarySelection == null) {
                throw new IllegalStateException("Secondary camera selection is unavailable");
            }
            glProcessor.configureSecondaryInput(
                    secondarySelection.recordingSize,
                    secondarySelection.sourceCropSize,
                    isCameraTimestampRealtime(secondarySelection.characteristics)
            );
            secondaryRecordingSurface = glProcessor.getSecondaryCameraSurface();
        } else {
            secondaryRecordingSurface = null;
        }
    }

    private void createRecordingPipelineWithFallback(
            @NonNull SurfaceTexture previewTexture
    ) throws IOException {
        try {
            createRecordingPipeline();
        } catch (IOException | RuntimeException e) {
            if (!dualActiveMode) throw e;
            diagnostics.log("camera dual-active fallback: reason=GL pipeline initialization failed"
                    + ", error=" + e);
            if (glProcessor != null) {
                glProcessor.stop();
                glProcessor = null;
            }
            if (recorder != null) {
                recorder.stop();
                recorder = null;
            }
            recordingSurface = null;
            secondaryRecordingSurface = null;
            dualActiveMode = false;
            glPreviewEnabled = shouldUseGlPreview();
            warmSwitchSupported = false;
            warmSwitchDisabled = true;
            if (!glPreviewEnabled) {
                previewTexture.setDefaultBufferSize(previewSize.getWidth(), previewSize.getHeight());
            }
            createRecordingPipeline();
        }
    }

    private void switchCameraIfNeeded(@NonNull RoundVideoSession.CameraFacing facing) {
        if (!active || switchingCamera || facing == activeFacing) return;
        switchingCamera = true;
        notifySwitchCompletion = true;
        torchEnabled = false;
        torchVerificationPending = false;
        zoomProgress = 0f;
        requestedZoomRatio = 1f;
        usingSeparateUltrawide = false;
        pendingBackUltrawideTarget = null;
        overrideCameraSelection = false;
        callback.onCameraSwitchStarted(facing);
        cameraSwitchStartedNs = SystemClock.elapsedRealtimeNanos();
        lastSwitchUsedWarmDevice = false;
        diagnostics.log("camera device switch started: from=" + activeFacing + ", to=" + facing);
        if (switchDualActiveCamera(facing)) {
            return;
        }
        if (dualActiveMode) {
            pendingWarmSwitchFacing = facing;
            diagnostics.log("camera switch path: waiting for DUAL_ACTIVE standby session");
            return;
        }
        if (glProcessor != null) glProcessor.beginCameraSwitch(activeFacing, facing);
        if (switchToWarmCamera(facing)) {
            return;
        }
        if (warmCameraOpening
                && warmCameraSelection != null
                && warmCameraSelection.facing == facing) {
            pendingWarmSwitchFacing = facing;
            diagnostics.log("camera switch path: waiting for warm device open");
            return;
        }
        continueSequentialSwitch();
    }

    private boolean switchDualActiveCamera(
            @NonNull RoundVideoSession.CameraFacing facing
    ) {
        if (!dualActiveMode
                || !activeDualSessionConfigured
                || !warmDualSessionConfigured
                || cameraDevice == null
                || warmCameraDevice == null
                || captureSession == null
                || warmCaptureSession == null
                || warmCameraSelection == null
                || warmCameraSelection.facing != facing
                || glProcessor == null) {
            return false;
        }

        CameraDevice previousDevice = cameraDevice;
        cameraDevice = warmCameraDevice;
        warmCameraDevice = previousDevice;

        CameraCaptureSession previousSession = captureSession;
        captureSession = warmCaptureSession;
        warmCaptureSession = previousSession;

        CaptureRequest.Builder previousBuilder = repeatingBuilder;
        repeatingBuilder = warmRepeatingBuilder;
        warmRepeatingBuilder = previousBuilder;

        Surface previousSurface = recordingSurface;
        recordingSurface = secondaryRecordingSurface;
        secondaryRecordingSurface = previousSurface;

        CameraSelection previousSelection = selectionForFacing(activeFacing);
        CameraSelection targetSelection = warmCameraSelection;
        warmCameraSelection = previousSelection;
        applySelection(targetSelection);
        activeFacing = facing;
        try {
            repeatingBuilder = createRepeatingRequestBuilder(
                    cameraDevice,
                    recordingSurface,
                    targetSelection,
                    true,
                    false
            );
            captureSession.setRepeatingRequest(
                    repeatingBuilder.build(),
                    captureCallback,
                    cameraHandler
            );
            if (warmCameraSelection != null) {
                warmRepeatingBuilder = createRepeatingRequestBuilder(
                        warmCameraDevice,
                        secondaryRecordingSurface,
                        warmCameraSelection,
                        false,
                        false
                );
                warmCaptureSession.setRepeatingRequest(
                        warmRepeatingBuilder.build(),
                        captureCallback,
                        cameraHandler
                );
            }
        } catch (CameraAccessException | IllegalArgumentException | IllegalStateException e) {
            fallbackFromDualMode("role switch request failed", e, false);
            return true;
        }
        activeInputSecondary = !activeInputSecondary;
        long switchStartedNs = cameraSwitchStartedNs;
        RoundVideoSession.CameraFacing switchedFacing = facing;
        glProcessor.setSecondaryInputActive(activeInputSecondary, () -> previewView.post(() -> {
            if (!active || activeFacing != switchedFacing) return;
            diagnostics.log("camera switch first preview frame: path=DUAL_ACTIVE"
                    + ", totalElapsedMs=" + elapsedMs(switchStartedNs));
            callback.onCameraSwitchFirstFrame();
        }));

        activeDualSessionConfigured = true;
        warmDualSessionConfigured = true;
        lastSwitchUsedWarmDevice = true;
        notifySwitchCompletion = false;
        switchingCamera = false;
        awaitingSwitchPreviewFrame = false;
        resetCaptureFpsMeasurement();

        diagnostics.log("camera switch path: DUAL_ACTIVE, activeId=" + cameraDevice.getId()
                + ", standbyId=" + warmCameraDevice.getId()
                + ", input=" + (activeInputSecondary ? 1 : 0)
                + ", elapsedMs=" + elapsedMs(cameraSwitchStartedNs));
        previewView.post(RoundVideoCameraController.this::updatePreviewTransform);
        callback.onConfigured(
                new CameraInfo(
                        cameraId,
                        activeFacing,
                        activeCameraResolution,
                        activeFrameRate,
                        previewSize,
                        recordingSize,
                        minimumZoomRatio,
                        maximumZoomRatio,
                        ultrawideAvailable,
                        isTorchAvailable()
                ),
                true
        );
        return true;
    }

    private void completePendingDualSwitchIfReady() {
        RoundVideoSession.CameraFacing pending = pendingWarmSwitchFacing;
        if (pending == null
                || !dualActiveMode
                || !activeDualSessionConfigured
                || !warmDualSessionConfigured) {
            return;
        }
        pendingWarmSwitchFacing = null;
        if (!switchDualActiveCamera(pending)) {
            switchingCamera = false;
            switchCameraIfNeeded(pending);
        }
    }

    private void continueSequentialSwitch() {
        pendingWarmSwitchFacing = null;
        lastSwitchUsedWarmDevice = false;
        diagnostics.log("camera switch path: sequential"
                + (warmSwitchSupported
                ? ", reason=warm device not ready"
                : ", reason=concurrent pair unavailable"));
        closeCaptureSession();
        if (cameraDevice != null) {
            CameraDevice device = cameraDevice;
            cameraDevice = null;
            cameraCloseRequestedNs = SystemClock.elapsedRealtimeNanos();
            device.close();
        } else if (!opening) {
            switchingCamera = false;
            openCameraIfReady();
        }
    }

    private final CameraDevice.StateCallback deviceCallback = new CameraDevice.StateCallback() {
        @Override
        public void onOpened(@NonNull CameraDevice device) {
            opening = false;
            diagnostics.log("camera opened: id=" + device.getId()
                    + ", elapsedMs=" + elapsedMs(cameraOpenRequestedNs)
                    + (notifySwitchCompletion ? ", switchElapsedMs="
                    + elapsedMs(cameraSwitchStartedNs) : ""));
            if (!active || switchingCamera) {
                device.close();
                return;
            }
            cameraDevice = device;
            if (dualActiveMode) {
                if (warmCameraOpening || warmCameraDevice == null) {
                    diagnostics.log("active camera opened; waiting for dual peer before sessions");
                } else {
                    createDualCaptureSessions();
                }
            } else {
                createCaptureSession();
            }
        }

        @Override
        public void onDisconnected(@NonNull CameraDevice device) {
            opening = false;
            diagnostics.log("camera disconnected: id=" + device.getId());
            if (isWarmSwitchRecoveryDevice(device)) {
                diagnostics.log("camera disconnected while warm-switch recovery is closing it: id="
                        + device.getId());
                device.close();
                return;
            }
            if (device == warmCameraDevice) {
                if (dualActiveMode) {
                    handleWarmDeviceFailure(device, "disconnected", null);
                    return;
                }
                warmCameraDevice = null;
                closingStandbyDevice = device;
                device.close();
                disableWarmSwitch("standby device disconnected", null);
                return;
            }
            boolean unexpected = active
                    && !stopping
                    && !switchingCamera
                    && !reopenAfterCameraClose;
            if (cameraDevice == device) {
                closeCaptureSession();
                cameraDevice = null;
            }
            device.close();
            if (unexpected) {
                reportCameraLoss(new IllegalStateException("Camera device disconnected"));
            }
        }

        @Override
        public void onError(@NonNull CameraDevice device, int error) {
            opening = false;
            if (isWarmSwitchRecoveryDevice(device)) {
                diagnostics.log("camera error while warm-switch recovery is closing it: id="
                        + device.getId() + ", error=" + cameraErrorName(error)
                        + " (" + error + ")");
                device.close();
                return;
            }
            if (device == warmCameraDevice) {
                if (dualActiveMode) {
                    handleWarmDeviceFailure(
                            device,
                            "error=" + cameraErrorName(error) + " (" + error + ")",
                            null
                    );
                    return;
                }
                warmCameraDevice = null;
                closingStandbyDevice = device;
                device.close();
                disableWarmSwitch("standby device error=" + cameraErrorName(error)
                        + " (" + error + ")", null);
                return;
            }
            if (cameraDevice == device) {
                closeCaptureSession();
                cameraDevice = null;
            }
            device.close();
            reportCameraLoss(new IllegalStateException("Camera device error: "
                    + cameraErrorName(error) + " (" + error + ")"));
        }

        @Override
        public void onClosed(@NonNull CameraDevice device) {
            if (handleWarmSwitchRecoveryClosed(device)) return;
            if (handleStandbyCameraClosed(device)) return;
            if (device == warmCameraDevice) {
                warmCameraDevice = null;
                diagnostics.log("standby camera closed: id=" + device.getId());
                return;
            }
            if (switchingCamera) {
                diagnostics.log("camera closed for sequential switch: elapsedMs="
                        + elapsedMs(cameraCloseRequestedNs)
                        + ", switchElapsedMs=" + elapsedMs(cameraSwitchStartedNs));
                switchingCamera = false;
                if (active) openCameraIfReady();
            } else if (reopenAfterCameraClose) {
                reopenAfterCameraClose = false;
                if (active) openCameraIfReady();
            }
        }
    };

    private final CameraDevice.StateCallback warmDeviceCallback =
            new CameraDevice.StateCallback() {
                @Override
                public void onOpened(@NonNull CameraDevice device) {
                    warmCameraOpening = false;
                    if (!active || stopping || warmSwitchDisabled
                            || warmCameraSelection == null
                            || !device.getId().equals(warmCameraSelection.id)) {
                        diagnostics.log("stale warm camera open ignored: id=" + device.getId());
                        device.close();
                        return;
                    }
                    warmCameraDevice = device;
                    diagnostics.log("warm camera opened: id=" + device.getId()
                            + ", facing=" + warmCameraSelection.facing
                            + ", elapsedMs=" + elapsedMs(warmCameraOpenRequestedNs));
                    if (cameraDevice != null && captureSession == null
                            && !switchingCamera) {
                        if (dualActiveMode) {
                            diagnostics.log("both camera devices opened; configuring dual sessions");
                            createDualCaptureSessions();
                        } else {
                            diagnostics.log("both camera devices opened; configuring active session");
                            createCaptureSession();
                        }
                    }
                    RoundVideoSession.CameraFacing pending = pendingWarmSwitchFacing;
                    if (pending != null && pending == warmCameraSelection.facing) {
                        pendingWarmSwitchFacing = null;
                        if (!switchToWarmCamera(pending)) {
                            continueSequentialSwitch();
                        }
                    }
                }

                @Override
                public void onDisconnected(@NonNull CameraDevice device) {
                    if (isWarmSwitchRecoveryDevice(device)) {
                        diagnostics.log("warm camera disconnected while recovery is closing it: id="
                                + device.getId());
                        device.close();
                        return;
                    }
                    handleWarmDeviceFailure(device, "disconnected", null);
                }

                @Override
                public void onError(@NonNull CameraDevice device, int error) {
                    if (isWarmSwitchRecoveryDevice(device)) {
                        diagnostics.log("warm camera error while recovery is closing it: id="
                                + device.getId() + ", error=" + cameraErrorName(error)
                                + " (" + error + ")");
                        device.close();
                        return;
                    }
                    handleWarmDeviceFailure(
                            device,
                            "error=" + cameraErrorName(error) + " (" + error + ")",
                            new IllegalStateException("Warm camera device error: "
                                    + cameraErrorName(error) + " (" + error + ")")
                    );
                }

                @Override
                public void onClosed(@NonNull CameraDevice device) {
                    if (handleWarmSwitchRecoveryClosed(device)) return;
                    if (handleStandbyCameraClosed(device)) return;
                    if (device == warmCameraDevice) {
                        warmCameraDevice = null;
                        diagnostics.log("standby camera closed: id=" + device.getId());
                    }
                    if (reopenAfterCameraClose) {
                        reopenAfterCameraClose = false;
                        if (active) openCameraIfReady();
                    }
                }
            };

    private void openInitialWarmCameraIfNeeded() {
        if (!warmSwitchSupported || warmSwitchDisabled
                || warmCameraOpening || warmCameraDevice != null) {
            return;
        }
        CameraSelection selection = selectionForFacing(
                selectedFacing == RoundVideoSession.CameraFacing.FRONT
                        ? RoundVideoSession.CameraFacing.BACK
                        : RoundVideoSession.CameraFacing.FRONT
        );
        requestWarmCameraOpen(selection);
    }

    @SuppressLint("MissingPermission")
    private void requestWarmCameraOpen(@Nullable CameraSelection selection) {
        if (selection == null || warmCameraOpening || warmCameraDevice != null) return;
        try {
            warmCameraSelection = selection;
            warmCameraOpening = true;
            warmCameraOpenRequestedNs = SystemClock.elapsedRealtimeNanos();
            diagnostics.log("warm camera open requested: id=" + selection.id
                    + ", facing=" + selection.facing);
            cameraManager.openCamera(selection.id, warmDeviceCallback, cameraHandler);
        } catch (Exception e) {
            warmCameraOpening = false;
            disableWarmSwitch("open request failed", e);
        }
    }

    private boolean switchToWarmCamera(@NonNull RoundVideoSession.CameraFacing facing) {
        CameraDevice targetDevice = warmCameraDevice;
        CameraSelection targetSelection = warmCameraSelection;
        if (targetDevice == null || targetSelection == null
                || targetSelection.facing != facing) {
            return false;
        }
        SurfaceTexture previewTexture = previewView.getSurfaceTexture();
        if (previewTexture == null) {
            disableWarmSwitch("preview SurfaceTexture unavailable", null);
            return false;
        }

        CameraDevice previousDevice = cameraDevice;
        CameraSelection previousSelection = activeFacing == null
                ? null
                : selectionForFacing(activeFacing);
        closeCaptureSession();
        warmCameraDevice = previousDevice;
        warmCameraSelection = previousSelection;
        cameraDevice = targetDevice;
        applySelection(targetSelection);
        previewTexture.setDefaultBufferSize(previewSize.getWidth(), previewSize.getHeight());
        if (glProcessor != null) {
            glProcessor.updateInputConfiguration(
                    recordingSize,
                    sourceCropSize,
                    isCameraTimestampRealtime()
            );
            recordingSurface = glProcessor.getCameraSurface();
        }
        lastSwitchUsedWarmDevice = true;
        diagnostics.log("camera switch path: warm device, targetId=" + cameraId
                + ", standbyId=" + (previousDevice == null
                ? "none" : previousDevice.getId())
                + ", preparationMs=" + elapsedMs(cameraSwitchStartedNs));
        createCaptureSession();
        return true;
    }

    private void handleWarmDeviceFailure(
            @NonNull CameraDevice device,
            @NonNull String reason,
            @Nullable Exception activeError
    ) {
        boolean promoted = device == cameraDevice;
        if (!promoted && dualActiveMode) {
            diagnostics.log("camera dual-active fallback: reason=standby device " + reason
                    + (activeError == null ? "" : ", error=" + activeError));
            dualActiveMode = false;
            warmSwitchSupported = false;
            warmSwitchDisabled = true;
            warmCameraOpening = false;
            warmCameraDevice = null;
            warmCameraSelection = null;
            closeWarmCaptureSession();
            closingStandbyDevice = device;
            retryCaptureSessionAfterStandbyClose = active
                    && cameraDevice != null
                    && captureSession == null
                    && !switchingCamera;
            device.close();
            return;
        }
        if (device == warmCameraDevice) warmCameraDevice = null;
        warmCameraOpening = false;
        device.close();
        if (promoted) {
            closeCaptureSession();
            cameraDevice = null;
            if (activeError != null) reportError(activeError);
            else reportError(new IllegalStateException("Active warm camera " + reason));
            return;
        }
        disableWarmSwitch("standby device " + reason, activeError);
        if (pendingWarmSwitchFacing != null) {
            continueSequentialSwitch();
        } else if (active && cameraDevice != null && captureSession == null
                && !switchingCamera) {
            diagnostics.log("warm camera failed during startup; configuring active camera only");
            createCaptureSession();
        }
    }

    private void disableWarmSwitch(@NonNull String reason, @Nullable Exception error) {
        warmSwitchDisabled = true;
        warmSwitchSupported = false;
        dualActiveMode = false;
        diagnostics.log("camera warm-switch disabled: reason=" + reason
                + (error == null ? "" : ", error=" + error));
        closeWarmCaptureSession();
        CameraDevice warm = warmCameraDevice;
        warmCameraDevice = null;
        warmCameraSelection = null;
        if (warm != null && warm != cameraDevice) {
            closingStandbyDevice = warm;
            warm.close();
        }
    }

    private void retryCaptureSessionWithoutWarmCamera(
            @NonNull String reason,
            @Nullable Exception error
    ) {
        retryCaptureSessionAfterStandbyClose = true;
        disableWarmSwitch(reason, error);
        if (closingStandbyDevice == null) {
            retryCaptureSessionAfterStandbyClose = false;
            createCaptureSession();
        } else {
            diagnostics.log("capture session retry waiting for standby camera close: id="
                    + closingStandbyDevice.getId());
        }
    }

    private boolean handleStandbyCameraClosed(@NonNull CameraDevice device) {
        if (device != closingStandbyDevice) return false;
        closingStandbyDevice = null;
        diagnostics.log("standby camera closed: id=" + device.getId());
        if (retryCaptureSessionAfterStandbyClose) {
            retryCaptureSessionAfterStandbyClose = false;
            if (active && !stopping && cameraDevice != null) {
                diagnostics.log("retrying capture session after standby camera closed");
                createCaptureSession();
            }
        } else if (switchingCamera && pendingWarmSwitchFacing != null) {
            diagnostics.log("continuing pending switch after DUAL_ACTIVE fallback");
            continueSequentialSwitch();
        }
        return true;
    }

    private void recoverWarmSwitchAsSequential(
            @NonNull String reason,
            @Nullable Exception error
    ) {
        if (warmSwitchRecoveryPending) return;
        warmSwitchRecoveryPending = true;
        warmSwitchDisabled = true;
        warmSwitchSupported = false;
        retryCaptureSessionAfterStandbyClose = false;
        pendingWarmSwitchFacing = null;
        lastSwitchUsedWarmDevice = false;
        opening = false;
        closeCaptureSession();
        closeWarmCaptureSession();

        warmRecoveryActiveDevice = cameraDevice;
        warmRecoveryStandbyDevice = warmCameraDevice;
        cameraDevice = null;
        warmCameraDevice = null;
        warmCameraSelection = null;
        if (closingStandbyDevice == warmRecoveryActiveDevice
                || closingStandbyDevice == warmRecoveryStandbyDevice) {
            closingStandbyDevice = null;
        }

        diagnostics.log("camera warm-switch recovery started: reason=" + reason
                + ", target=" + requestedFacing
                + ", targetId=" + deviceId(warmRecoveryActiveDevice)
                + ", standbyId=" + deviceId(warmRecoveryStandbyDevice)
                + ", fps=" + (activeFrameRate == null
                ? "unknown" : activeFrameRate.getValue())
                + ", switchElapsedMs=" + elapsedMs(cameraSwitchStartedNs)
                + (error == null ? "" : ", error=" + error));

        if (warmRecoveryActiveDevice != null) warmRecoveryActiveDevice.close();
        if (warmRecoveryStandbyDevice != null
                && warmRecoveryStandbyDevice != warmRecoveryActiveDevice) {
            warmRecoveryStandbyDevice.close();
        }
        maybeCompleteWarmSwitchRecovery();
    }

    private boolean isWarmSwitchRecoveryDevice(@NonNull CameraDevice device) {
        return warmSwitchRecoveryPending
                && (device == warmRecoveryActiveDevice || device == warmRecoveryStandbyDevice);
    }

    private boolean handleWarmSwitchRecoveryClosed(@NonNull CameraDevice device) {
        if (!isWarmSwitchRecoveryDevice(device)) return false;
        if (device == warmRecoveryActiveDevice) warmRecoveryActiveDevice = null;
        if (device == warmRecoveryStandbyDevice) warmRecoveryStandbyDevice = null;
        diagnostics.log("camera closed for warm-switch recovery: id=" + device.getId()
                + ", targetRemaining=" + deviceId(warmRecoveryActiveDevice)
                + ", standbyRemaining=" + deviceId(warmRecoveryStandbyDevice));
        maybeCompleteWarmSwitchRecovery();
        return true;
    }

    private void maybeCompleteWarmSwitchRecovery() {
        if (!warmSwitchRecoveryPending
                || warmRecoveryActiveDevice != null
                || warmRecoveryStandbyDevice != null) {
            return;
        }
        warmSwitchRecoveryPending = false;
        switchingCamera = false;
        diagnostics.log("camera warm-switch recovery reopening target sequentially: facing="
                + requestedFacing + ", switchElapsedMs=" + elapsedMs(cameraSwitchStartedNs));
        if (active && !stopping) openCameraIfReady();
    }

    @NonNull
    private static String deviceId(@Nullable CameraDevice device) {
        return device == null ? "none" : device.getId();
    }

    private void createDualCaptureSessions() {
        CameraDevice activeDevice = cameraDevice;
        CameraDevice standbyDevice = warmCameraDevice;
        if (!dualActiveMode
                || activeDevice == null
                || standbyDevice == null
                || recordingSurface == null
                || secondaryRecordingSurface == null
                || captureSession != null
                || warmCaptureSession != null) {
            return;
        }
        activeDualSessionConfigured = false;
        warmDualSessionConfigured = false;
        try {
            captureSessionRequestedNs = SystemClock.elapsedRealtimeNanos();
            diagnostics.log("dual capture sessions requested: activeId="
                    + activeDevice.getId() + ", standbyId=" + standbyDevice.getId()
                    + ", input=" + recordingSize + ", fpsRange=" + activeFpsRange);
            activeDevice.createCaptureSession(
                    Arrays.asList(recordingSurface),
                    sessionCallback,
                    cameraHandler
            );
            standbyDevice.createCaptureSession(
                    Arrays.asList(secondaryRecordingSurface),
                    warmSessionCallback,
                    cameraHandler
            );
        } catch (CameraAccessException | IllegalArgumentException e) {
            fallbackFromDualMode("session request failed", e, false);
        }
    }

    private final CameraCaptureSession.StateCallback warmSessionCallback =
            new CameraCaptureSession.StateCallback() {
                @Override
                public void onConfigured(@NonNull CameraCaptureSession session) {
                    if (!active || !dualActiveMode || warmCameraDevice == null
                            || session.getDevice() != warmCameraDevice
                            || secondaryRecordingSurface == null
                            || warmCameraSelection == null) {
                        diagnostics.log("stale standby capture session ignored: id="
                                + session.getDevice().getId());
                        session.close();
                        return;
                    }
                    try {
                        warmCaptureSession = session;
                        warmRepeatingBuilder = createRepeatingRequestBuilder(
                                warmCameraDevice,
                                secondaryRecordingSurface,
                                warmCameraSelection,
                                false,
                                true
                        );
                        session.setRepeatingRequest(
                                warmRepeatingBuilder.build(),
                                captureCallback,
                                cameraHandler
                        );
                        warmDualSessionConfigured = true;
                        diagnostics.log("standby capture session configured: id="
                                + session.getDevice().getId()
                                + ", elapsedMs=" + elapsedMs(captureSessionRequestedNs));
                        completePendingDualSwitchIfReady();
                    } catch (Exception e) {
                        fallbackFromDualMode("standby request submission failed", e, true);
                    }
                }

                @Override
                public void onConfigureFailed(@NonNull CameraCaptureSession session) {
                    session.close();
                    if (!dualActiveMode || warmCameraDevice == null
                            || session.getDevice() != warmCameraDevice) {
                        return;
                    }
                    fallbackFromDualMode("standby session configuration failed", null, true);
                }

                @Override
                public void onClosed(@NonNull CameraCaptureSession session) {
                    if (warmCaptureSession == session) {
                        warmCaptureSession = null;
                        warmRepeatingBuilder = null;
                        warmDualSessionConfigured = false;
                    }
                }
            };

    private void fallbackFromDualMode(
            @NonNull String reason,
            @Nullable Exception error,
            boolean keepActiveSession
    ) {
        if (!dualActiveMode) return;
        diagnostics.log("camera dual-active fallback: reason=" + reason
                + ", keepActive=" + keepActiveSession
                + (error == null ? "" : ", error=" + error));
        dualActiveMode = false;
        warmSwitchSupported = false;
        warmSwitchDisabled = true;
        activeDualSessionConfigured = false;
        warmDualSessionConfigured = false;
        if (!keepActiveSession || captureSession == null) {
            recoverWarmSwitchAsSequential("DUAL_ACTIVE " + reason, error);
            return;
        }
        closeWarmCaptureSession();
        CameraDevice standby = warmCameraDevice;
        warmCameraDevice = null;
        warmCameraSelection = null;
        if (standby != null) {
            closingStandbyDevice = standby;
            standby.close();
        }
        if (closingStandbyDevice == null
                && switchingCamera
                && pendingWarmSwitchFacing != null) {
            continueSequentialSwitch();
        }
    }

    private void createCaptureSession() {
        CameraDevice device = cameraDevice;
        if (device == null || previewSurface == null || recordingSurface == null) return;
        try {
            captureSessionRequestedNs = SystemClock.elapsedRealtimeNanos();
            diagnostics.log("capture session requested: preview=" + previewSize
                    + ", recording=" + recordingSize
                    + ", fpsRange=" + activeFpsRange
                    + ", glPreview=" + glPreviewEnabled);
            if (activeHighSpeed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                diagnostics.log("high-speed capture session requested: divisor=" + activeFrameDivisor);
                device.createConstrainedHighSpeedCaptureSession(
                        glPreviewEnabled
                                ? Arrays.asList(recordingSurface)
                                : Arrays.asList(previewSurface, recordingSurface),
                        sessionCallback,
                        cameraHandler
                );
            } else {
                device.createCaptureSession(
                        glPreviewEnabled
                                ? Arrays.asList(recordingSurface)
                                : Arrays.asList(previewSurface, recordingSurface),
                        sessionCallback,
                        cameraHandler
                );
            }
        } catch (CameraAccessException | IllegalArgumentException e) {
            if (warmCameraDevice != null && !warmSwitchDisabled) {
                if (switchingCamera && lastSwitchUsedWarmDevice) {
                    recoverWarmSwitchAsSequential("session request failed", e);
                } else {
                    diagnostics.log("camera session request failed with warm device open: " + e);
                    retryCaptureSessionWithoutWarmCamera("session request failed", e);
                }
            } else if (activeFrameRate != null && activeFrameRate != RoundVideoSession.FrameRate.FPS_30) {
                fallbackTo30Fps("high fps session creation rejected", e);
            } else {
                reportError(e);
            }
        }
    }

    private final CameraCaptureSession.StateCallback sessionCallback =
            new CameraCaptureSession.StateCallback() {
                @Override
                public void onConfigured(@NonNull CameraCaptureSession session) {
                    if (!active || cameraDevice == null
                            || session.getDevice() != cameraDevice) {
                        diagnostics.log("stale capture session ignored: deviceId="
                                + session.getDevice().getId());
                        session.close();
                        return;
                    }
                    captureSession = session;
                    try {
                        activeFacing = selectedFacing;
                        repeatingBuilder = createRepeatingRequestBuilder(true);
                        if (glProcessor != null) {
                            glProcessor.setHighSpeedFrameDivisor(
                                    activeHighSpeed ? activeFrameDivisor : 1);
                            int targetFps = encoderFrameRate > 0 ? encoderFrameRate : resolveMaxSessionEncoderFps();
                            glProcessor.setTargetOutputFps(targetFps);
                            glProcessor.onCameraSessionConfigured();
                        }
                        boolean pendingDualSwitch = dualActiveMode
                                && pendingWarmSwitchFacing != null;
                        boolean wasSwitch = notifySwitchCompletion && !pendingDualSwitch;
                        submitRepeatingRequest();
                        if (dualActiveMode) activeDualSessionConfigured = true;
                        if (!pendingDualSwitch) notifySwitchCompletion = false;
                        if (wasSwitch) switchingCamera = false;
                        awaitingSwitchPreviewFrame = wasSwitch;
                        diagnostics.log("capture session configured: facing=" + activeFacing
                                + ", fpsRange=" + activeFpsRange
                                + ", elapsedMs=" + elapsedMs(captureSessionRequestedNs)
                                + ", segmentElapsedMs=" + elapsedMs(segmentStartedNs)
                                + (wasSwitch ? ", switchPath="
                                + (lastSwitchUsedWarmDevice ? "WARM_DEVICE" : "SEQUENTIAL")
                                + ", switchElapsedMs=" + elapsedMs(cameraSwitchStartedNs) : ""));
                        previewView.post(RoundVideoCameraController.this::updatePreviewTransform);
                        callback.onConfigured(
                                new CameraInfo(
                                        cameraId,
                                        activeFacing,
                                        activeCameraResolution,
                                        activeFrameRate,
                                        previewSize,
                                        recordingSize,
                                        minimumZoomRatio,
                                        maximumZoomRatio,
                                        ultrawideAvailable,
                                        isTorchAvailable()
                                ),
                                wasSwitch
                        );
                        if (pendingDualSwitch) {
                            completePendingDualSwitchIfReady();
                        } else if (requestedFacing != activeFacing) {
                            switchCameraIfNeeded(requestedFacing);
                        } else if (pendingBackUltrawideTarget != null && activeFacing == RoundVideoSession.CameraFacing.BACK) {
                            boolean pendingUltrawide = pendingBackUltrawideTarget;
                            pendingBackUltrawideTarget = null;
                            switchBackUltrawideCamera(pendingUltrawide);
                        }
                    } catch (Exception e) {
                        if (dualActiveMode) {
                            fallbackFromDualMode("active request submission failed", e, false);
                        } else if (switchingCamera && lastSwitchUsedWarmDevice) {
                            recoverWarmSwitchAsSequential("request submission failed", e);
                        } else if (activeFrameRate != null && activeFrameRate != RoundVideoSession.FrameRate.FPS_30) {
                            fallbackTo30Fps("high fps request submission rejected", e);
                        } else {
                            reportError(e);
                        }
                    }
                }

                @Override
                public void onConfigureFailed(@NonNull CameraCaptureSession session) {
                    session.close();
                    if (cameraDevice == null || session.getDevice() != cameraDevice) {
                        diagnostics.log("stale capture session configuration failure ignored: id="
                                + session.getDevice().getId());
                        return;
                    }
                    if (captureSession == session) {
                        captureSession = null;
                        repeatingBuilder = null;
                    }
                    if (!active || cameraDevice == null || stopping) {
                        diagnostics.log("stale capture session configuration failure ignored");
                        return;
                    }
                    if (dualActiveMode) {
                        fallbackFromDualMode(
                                "active session configuration failed",
                                null,
                                false
                        );
                        return;
                    }
                    if (warmCameraDevice != null && !warmSwitchDisabled) {
                        if (switchingCamera && lastSwitchUsedWarmDevice) {
                            recoverWarmSwitchAsSequential(
                                    "session configuration failed",
                                    null
                            );
                        } else {
                            diagnostics.log("camera session configuration failed with warm device "
                                    + "open");
                            retryCaptureSessionWithoutWarmCamera(
                                    "session configuration failed",
                                    null
                            );
                        }
                        return;
                    }
                    if (activeFrameRate != null && activeFrameRate != RoundVideoSession.FrameRate.FPS_30) {
                        fallbackTo30Fps("high fps session configuration failed", null);
                    } else {
                        reportError(new IllegalStateException(
                                "Camera capture session configuration failed"
                        ));
                    }
                }

                @Override
                public void onClosed(@NonNull CameraCaptureSession session) {
                    if (captureSession != session) return;
                    captureSession = null;
                    repeatingBuilder = null;
                    torchVerificationPending = false;
                    diagnostics.log("capture session closed");
                }
            };

    private void startRecordingAfterFirstFrame() {
        if (!active || captureSession == null || recorder == null || recorder.isStarted()) return;
        try {
            RoundVideoCodecRecorder currentRecorder = recorder;
            commonStartRecorder = currentRecorder;
            Handler handler = cameraHandler;
            if (handler != null) {
                handler.removeCallbacks(commonStartTimeoutRunnable);
                handler.postDelayed(commonStartTimeoutRunnable, COMMON_START_TIMEOUT_MS);
            }
            currentRecorder.startRecording(
                    () -> postToCameraThread(
                            () -> startVideoAfterAudioReady(currentRecorder)
                    ),
                    () -> postToCameraThread(
                            () -> announceRecordingStarted(currentRecorder)
                    )
            );
            diagnostics.log("first camera frame received; audio startup requested: segmentElapsedMs="
                    + elapsedMs(segmentStartedNs));
        } catch (RuntimeException e) {
            cancelCommonStartWait();
            reportError(e);
        }
    }

    private void startVideoAfterAudioReady(
            @NonNull RoundVideoCodecRecorder expectedRecorder
    ) {
        if (!active || stopping || recorder != expectedRecorder
                || captureSession == null || glProcessor == null) {
            return;
        }
        try {
            glProcessor.startRecording(expectedRecorder.getTimeOriginNs());
            diagnostics.log("common A/V start armed; waiting for next camera frame: segmentElapsedMs="
                    + elapsedMs(segmentStartedNs));
        } catch (RuntimeException e) {
            cancelCommonStartWait();
            reportError(e);
        }
    }

    private void announceRecordingStarted(
            @NonNull RoundVideoCodecRecorder expectedRecorder
    ) {
        if (!active || stopping || recorder != expectedRecorder) return;
        cancelCommonStartWait();
        if (encoderFrameRate == 0) encoderFrameRate = expectedRecorder.getVideoFrameRate();
        diagnostics.log("common A/V start completed: segmentElapsedMs="
                + elapsedMs(segmentStartedNs));
        callback.onRecordingStarted();
    }

    private void postToCameraThread(@NonNull Runnable runnable) {
        Handler handler = cameraHandler;
        if (handler != null) handler.post(runnable);
    }

    private void cancelCommonStartWait() {
        Handler handler = cameraHandler;
        if (handler != null) handler.removeCallbacks(commonStartTimeoutRunnable);
        commonStartRecorder = null;
    }

    private boolean lastZoomWasUltrawide;

    private void applyZoomUpdate() {
        CameraCaptureSession session = captureSession;
        CaptureRequest.Builder builder = repeatingBuilder;
        if (!active || session == null || cameraDevice == null) return;
        final boolean isUltrawide = requestedZoomRatio < 0.99f;
        if (builder == null || isUltrawide != lastZoomWasUltrawide) {
            applyRepeatingRequest();
            return;
        }
        try {
            applyZoom(builder);
            submitRepeatingRequest();
        } catch (IllegalStateException e) {
            if (dualActiveMode) {
                fallbackFromDualMode("active zoom request rejected", e, false);
            } else {
                recoverFromClosedCamera(session, e);
            }
        } catch (CameraAccessException | IllegalArgumentException e) {
            diagnostics.log("zoom request rejected: " + e);
        }
    }

    private void applyRepeatingRequest() {
        CameraCaptureSession session = captureSession;
        if (!active || session == null || cameraDevice == null) return;
        try {
            repeatingBuilder = createRepeatingRequestBuilder(false);
            submitRepeatingRequest();
        } catch (IllegalStateException e) {
            if (dualActiveMode) {
                fallbackFromDualMode("active repeating request rejected", e, false);
            } else {
                recoverFromClosedCamera(session, e);
            }
        } catch (CameraAccessException | IllegalArgumentException e) {
            if (dualActiveMode) {
                fallbackFromDualMode("active repeating request failed", e, false);
            } else if (activeFrameRate != null && activeFrameRate != RoundVideoSession.FrameRate.FPS_30) {
                fallbackTo30Fps("high fps updated request rejected", e);
            } else {
                reportError(e);
            }
        }
    }

    private void recoverFromClosedCamera(
            @NonNull CameraCaptureSession session,
            @NonNull IllegalStateException error
    ) {
        if (!active || stopping || session != captureSession) {
            diagnostics.log("stale repeating request rejection ignored: " + error.getMessage());
            return;
        }

        diagnostics.log("repeating request rejected by closed camera; reopening device: "
                + error.getMessage());
        closeCaptureSession();
        CameraDevice device = cameraDevice;
        cameraDevice = null;
        opening = false;
        if (device != null) {
            reopenAfterCameraClose = true;
            device.close();
        } else {
            openCameraIfReady();
        }
    }

    @NonNull
    private CaptureRequest.Builder createRepeatingRequestBuilder(boolean logConfiguration)
            throws CameraAccessException {
        CameraDevice device = cameraDevice;
        if (device == null || recordingSurface == null) {
            throw new IllegalStateException("Camera request surfaces are unavailable");
        }
        CameraSelection selection = captureSelection();
        return createRepeatingRequestBuilder(
                device,
                recordingSurface,
                selection,
                true,
                logConfiguration
        );
    }

    @NonNull
    private CaptureRequest.Builder createRepeatingRequestBuilder(
            @NonNull CameraDevice device,
            @NonNull Surface cameraInputSurface,
            @NonNull CameraSelection selection,
            boolean activeControls,
            boolean logConfiguration
    ) throws CameraAccessException {
        CaptureRequest.Builder builder = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
        if (activeControls && !glPreviewEnabled && previewSurface != null) {
            builder.addTarget(previewSurface);
        }
        builder.addTarget(cameraInputSurface);
        builder.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
        builder.set(
                CaptureRequest.CONTROL_CAPTURE_INTENT,
                CaptureRequest.CONTROL_CAPTURE_INTENT_VIDEO_RECORD
        );
        setContinuousVideoAf(builder, selection.characteristics);
        if (selection.fpsRange != null) {
            builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, selection.fpsRange);
            if (logConfiguration) {
                diagnostics.log("capture FPS range selected: " + selection.fpsRange
                        + ", cameraId=" + selection.id
                        + ", active=" + activeControls);
            }
        }
        if (app.exteraless.chats.ChatsConfig.cameraStabilization.Bool()
                && (!activeControls || (selection.facing != RoundVideoSession.CameraFacing.FRONT && requestedZoomRatio >= 0.99f))) {
            applyStabilization(builder, selection.characteristics, selection.highSpeed);
        } else {
            applyStabilization(builder, selection.characteristics, true);
        }
        if (activeControls) {
            lastZoomWasUltrawide = requestedZoomRatio < 0.99f;
        }
        if (activeControls) {
            applyZoom(builder);
            applyTorch(builder);
        } else {
            int[] aeModes = selection.characteristics.get(
                    CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES
            );
            if (contains(aeModes, CaptureRequest.CONTROL_AE_MODE_ON)) {
                builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
            }
            builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF);
        }
        requestGeneration++;
        builder.setTag(requestGeneration);
        if (torchVerificationPending) torchVerificationGeneration = requestGeneration;
        return builder;
    }

    private void submitRepeatingRequest() throws CameraAccessException {
        CameraCaptureSession session = captureSession;
        CaptureRequest.Builder builder = repeatingBuilder;
        if (session == null || builder == null) return;
        if (activeHighSpeed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                && session instanceof CameraConstrainedHighSpeedCaptureSession) {
            List<CaptureRequest> highSpeedRequests =
                    ((CameraConstrainedHighSpeedCaptureSession) session)
                            .createHighSpeedRequestList(builder.build());
            session.setRepeatingBurst(highSpeedRequests, captureCallback, cameraHandler);
            return;
        }
        CaptureRequest request = builder.build();
        session.setRepeatingRequest(request, captureCallback, cameraHandler);
    }

    private final CameraCaptureSession.CaptureCallback captureCallback =
            new CameraCaptureSession.CaptureCallback() {
                @Override
                public void onCaptureCompleted(
                        @NonNull CameraCaptureSession session,
                        @NonNull CaptureRequest request,
                        @NonNull TotalCaptureResult result
                ) {
                    if (session != captureSession) return;
                    verifyTorchResult(request, result);
                    Long timestampNs = result.get(CaptureResult.SENSOR_TIMESTAMP);
                    if (timestampNs == null || timestampNs <= captureFpsLastTimestampNs) return;
                    long callbackNs = SystemClock.elapsedRealtimeNanos();
                    if (captureFpsFirstTimestampNs == 0L) {
                        captureFpsFirstTimestampNs = timestampNs;
                        captureFrames = 1L;
                    } else {
                        recordCaptureSensorInterval(timestampNs - captureFpsLastTimestampNs);
                        captureFrames++;
                    }
                    if (captureLastCallbackNs != 0L) {
                        long callbackIntervalNs = callbackNs - captureLastCallbackNs;
                        captureCallbackIntervalCount++;
                        captureCallbackIntervalTotalNs += callbackIntervalNs;
                        captureCallbackIntervalMaximumNs = Math.max(
                                captureCallbackIntervalMaximumNs,
                                callbackIntervalNs
                        );
                    }
                    captureLastCallbackNs = callbackNs;
                    captureFpsLastTimestampNs = timestampNs;
                    long durationNs = timestampNs - captureFpsFirstTimestampNs;
                    if (durationNs < 3_000_000_000L) return;
                    float measuredFps = (captureFrames - 1L) * 1_000_000_000f / durationNs;
                    int expectedFps = activeFrameRate == null
                            ? 0
                            : activeFrameRate.getValue();
                    diagnostics.log("camera capture rate: measuredFps=" + measuredFps
                            + ", requestedFps=" + requestedFrameRate.getValue()
                            + ", activeFps=" + (expectedFps == 0 ? "unknown" : expectedFps)
                            + ", targetMet=" + (expectedFps == 0
                            || measuredFps >= expectedFps * 0.85f)
                            + ", fpsRange=" + activeFpsRange
                            + ", sensorIntervalMs={avg="
                            + averageMs(captureSensorIntervalTotalNs, captureSensorIntervalCount)
                            + ", min=" + nanosToMs(captureSensorIntervalMinimumNs)
                            + ", max=" + nanosToMs(captureSensorIntervalMaximumNs)
                            + ", jitter=" + standardDeviationMs(
                            captureSensorIntervalTotalNs,
                            captureSensorIntervalSquaredTotalNs,
                            captureSensorIntervalCount)
                            + "}, sensorGaps={over50ms=" + captureSensorGapsOver50Ms
                            + ", over100ms=" + captureSensorGapsOver100Ms
                            + "}, callbackIntervalMs={avg="
                            + averageMs(captureCallbackIntervalTotalNs, captureCallbackIntervalCount)
                            + ", max=" + nanosToMs(captureCallbackIntervalMaximumNs) + "}");
                    resetCaptureFpsMeasurement();
                    captureFpsFirstTimestampNs = timestampNs;
                    captureFpsLastTimestampNs = timestampNs;
                    captureFrames = 1L;
                    captureLastCallbackNs = callbackNs;
                    if (activeHighSpeed && !forceMax60Fps && measuredFps < 45f) {
                        fallbackThrottledHighSpeedToRegular60(measuredFps);
                    }
                }
            };

    private void fallbackThrottledHighSpeedToRegular60(float measuredFps) {
        if (!active || stopping || switchingCamera || cameraDevice == null || activeFacing == null) {
            return;
        }
        diagnostics.log("high-speed throttled (" + measuredFps + " fps); falling back to regular 60 fps");
        forceMax60Fps = true;
        frontSelection = null;
        backSelection = null;
        disableWarmSwitch("high-speed throttled below 45 fps", null);
        try {
            selectCameraAndSizes(activeFacing);
            if (activeHighSpeed) {
                return;
            }
            closeCaptureSession();
            SurfaceTexture previewTexture = previewView.getSurfaceTexture();
            if (!glPreviewEnabled && previewTexture != null) {
                previewTexture.setDefaultBufferSize(previewSize.getWidth(), previewSize.getHeight());
            }
            if (glProcessor != null) {
                glProcessor.setHighSpeedFrameDivisor(1);
                glProcessor.updateInputConfiguration(
                        recordingSize,
                        sourceCropSize,
                        isCameraTimestampRealtime()
                );
                recordingSurface = glProcessor.getCameraSurface();
            }
            resetCaptureFpsMeasurement();
            createCaptureSession();
        } catch (Exception e) {
            diagnostics.error("high-speed 60 fps watchdog fallback failed", e);
        }
    }

    private void verifyTorchResult(
            @NonNull CaptureRequest request,
            @NonNull TotalCaptureResult result
    ) {
        if (!torchVerificationPending) return;
        Object tag = request.getTag();
        if (!(tag instanceof Integer) || (Integer) tag != torchVerificationGeneration) return;
        torchVerificationFrames++;
        Integer resultMode = result.get(CaptureResult.FLASH_MODE);
        Integer flashState = result.get(CaptureResult.FLASH_STATE);
        boolean modeMatches = torchEnabled
                ? resultMode != null && resultMode == CaptureResult.FLASH_MODE_TORCH
                : resultMode == null || resultMode == CaptureResult.FLASH_MODE_OFF;
        boolean stateMatches = !torchEnabled
                || flashState == null
                || flashState == CaptureResult.FLASH_STATE_FIRED
                || flashState == CaptureResult.FLASH_STATE_PARTIAL;
        if (modeMatches && stateMatches) {
            diagnostics.log("torch result confirmed: enabled=" + torchEnabled
                    + ", resultMode=" + resultMode
                    + ", flashState=" + flashState
                    + ", frames=" + torchVerificationFrames
                    + ", retries=" + torchVerificationRetries);
            torchVerificationPending = false;
            return;
        }
        if (torchVerificationFrames == TORCH_VERIFICATION_RETRY_FRAME
                && torchVerificationRetries == 0) {
            torchVerificationRetries++;
            torchVerificationFrames = 0;
            diagnostics.log("torch result not applied; rebuilding request: enabled="
                    + torchEnabled
                    + ", resultMode=" + resultMode
                    + ", flashState=" + flashState);
            applyRepeatingRequest();
        } else if (torchVerificationFrames >= TORCH_VERIFICATION_FAILURE_FRAME) {
            diagnostics.log("torch result failed: enabled=" + torchEnabled
                    + ", resultMode=" + resultMode
                    + ", flashState=" + flashState
                    + ", retries=" + torchVerificationRetries);
            torchVerificationPending = false;
        }
    }

    private void recordPreviewInterval(long intervalNs) {
        previewIntervalCount++;
        previewIntervalTotalNs += intervalNs;
        previewIntervalSquaredTotalNs += (double) intervalNs * intervalNs;
        if (previewIntervalMinimumNs == 0L || intervalNs < previewIntervalMinimumNs) {
            previewIntervalMinimumNs = intervalNs;
        }
        previewIntervalMaximumNs = Math.max(previewIntervalMaximumNs, intervalNs);
        if (intervalNs > FRAME_GAP_WARNING_NS) previewGapsOver50Ms++;
        if (intervalNs > FRAME_GAP_SEVERE_NS) previewGapsOver100Ms++;
    }

    private void logPreviewFrameMetrics(long nowNs, long elapsedNs) {
        long timestampDurationNs = previewTimestampLastNs - previewTimestampFirstNs;
        float timestampFps = timestampDurationNs > 0L && previewTimestampFrames > 1L
                ? (previewTimestampFrames - 1L) * 1_000_000_000f / timestampDurationNs
                : 0f;
        diagnostics.log("preview frame delivery: callbackFps="
                + previewFrames * 1_000_000_000f / elapsedNs
                + ", timestampFps=" + timestampFps
                + ", callbackIntervalMs={avg="
                + averageMs(previewIntervalTotalNs, previewIntervalCount)
                + ", min=" + nanosToMs(previewIntervalMinimumNs)
                + ", max=" + nanosToMs(previewIntervalMaximumNs)
                + ", jitter=" + standardDeviationMs(
                previewIntervalTotalNs,
                previewIntervalSquaredTotalNs,
                previewIntervalCount)
                + "}, gaps={over50ms=" + previewGapsOver50Ms
                + ", over100ms=" + previewGapsOver100Ms
                + "}, nonMonotonicTimestamps=" + previewTimestampNonMonotonic
                + ", viewState={shown=" + previewView.isShown()
                + ", alpha=" + previewView.getAlpha()
                + ", windowVisibility=" + previewView.getWindowVisibility() + "}");
        resetPreviewFrameMetrics();
        previewFpsStartedNs = nowNs;
    }

    private void recordCaptureSensorInterval(long intervalNs) {
        captureSensorIntervalCount++;
        captureSensorIntervalTotalNs += intervalNs;
        captureSensorIntervalSquaredTotalNs += (double) intervalNs * intervalNs;
        if (captureSensorIntervalMinimumNs == 0L
                || intervalNs < captureSensorIntervalMinimumNs) {
            captureSensorIntervalMinimumNs = intervalNs;
        }
        captureSensorIntervalMaximumNs = Math.max(captureSensorIntervalMaximumNs, intervalNs);
        if (intervalNs > FRAME_GAP_WARNING_NS) captureSensorGapsOver50Ms++;
        if (intervalNs > FRAME_GAP_SEVERE_NS) captureSensorGapsOver100Ms++;
    }

    private void resetPreviewFrameMetrics() {
        previewFpsStartedNs = 0L;
        previewFrames = 0L;
        previewLastCallbackNs = 0L;
        previewLastTimestampNs = 0L;
        previewIntervalCount = 0L;
        previewIntervalTotalNs = 0L;
        previewIntervalSquaredTotalNs = 0d;
        previewIntervalMinimumNs = 0L;
        previewIntervalMaximumNs = 0L;
        previewGapsOver50Ms = 0L;
        previewGapsOver100Ms = 0L;
        previewTimestampFrames = 0L;
        previewTimestampFirstNs = 0L;
        previewTimestampLastNs = 0L;
        previewTimestampNonMonotonic = 0L;
    }

    private void applyZoom(@NonNull CaptureRequest.Builder builder) {
        float ratio = usingSeparateUltrawide ? 1f : requestedZoomRatio;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Range<Float> range = characteristics == null
                    ? null
                    : characteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
            if (range != null) {
                builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, clamp(ratio, range.getLower(), range.getUpper()));
                return;
            }
        }
        ratio = Math.max(1f, ratio);
        Rect activeArray = characteristics == null
                ? null
                : characteristics.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
        if (activeArray == null) return;
        int cropWidth = Math.max(1, Math.round(activeArray.width() / ratio));
        int cropHeight = Math.max(1, Math.round(activeArray.height() / ratio));
        int left = activeArray.centerX() - cropWidth / 2;
        int top = activeArray.centerY() - cropHeight / 2;
        zoomCropRect.set(left, top, left + cropWidth, top + cropHeight);
        builder.set(CaptureRequest.SCALER_CROP_REGION, zoomCropRect);
    }

    private void applyTorch(@NonNull CaptureRequest.Builder builder) {
        boolean enabled = torchEnabled && isTorchAvailable();
        int[] aeModes = characteristics == null
                ? null
                : characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES);
        if (contains(aeModes, CaptureRequest.CONTROL_AE_MODE_ON)) {
            builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
        }
        builder.set(
                CaptureRequest.FLASH_MODE,
                enabled
                        ? CaptureRequest.FLASH_MODE_TORCH
                        : CaptureRequest.FLASH_MODE_OFF
        );
        if (torchVerificationPending) {
            diagnostics.log("torch request configured: requested=" + torchEnabled
                    + ", applied=" + enabled
                    + ", aeMode=" + builder.get(CaptureRequest.CONTROL_AE_MODE)
                    + ", flashMode=" + builder.get(CaptureRequest.FLASH_MODE)
                    + ", cameraId=" + cameraId);
        }
    }

    private void selectCameraAndSizes(@NonNull RoundVideoSession.CameraFacing facing)
            throws CameraAccessException {
        CameraSelection cached = selectionForFacing(facing);
        if (cached != null) {
            applySelection(cached);
            diagnostics.log("camera outputs restored from cache: id=" + cached.id
                    + ", facing=" + facing
                    + ", preview=" + cached.previewSize
                    + ", recording=" + cached.recordingSize
                    + ", fps=" + cached.frameRate.getValue());
            return;
        }
        resolveSessionFrameRatePolicy();
        int requiredFacing = facing == RoundVideoSession.CameraFacing.FRONT
                ? CameraCharacteristics.LENS_FACING_FRONT
                : CameraCharacteristics.LENS_FACING_BACK;
        CameraCandidate fallbackCandidate = null;
        CameraCandidate selectedCandidate = null;
        for (String id : cameraManager.getCameraIdList()) {
            CameraCharacteristics candidate = cameraManager.getCameraCharacteristics(id);
            Integer candidateFacing = candidate.get(CameraCharacteristics.LENS_FACING);
            if (candidateFacing == null || candidateFacing != requiredFacing) continue;
            StreamConfigurationMap candidateMap = candidate.get(
                    CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP
            );
            if (candidateMap == null) {
                diagnostics.log("camera candidate rejected: id=" + id + ", reason=no stream map");
                continue;
            }
            Size[] candidateSizes = candidateMap.getOutputSizes(SurfaceTexture.class);
            if (candidateSizes == null || candidateSizes.length == 0) {
                diagnostics.log("camera candidate rejected: id=" + id
                        + ", reason=no SurfaceTexture outputs");
                continue;
            }
            try {
                float sensorAspect = readSensorAspectRatio(candidate);
                OutputPair regularPair = chooseOutputPair(
                        candidateSizes,
                        outputResolution,
                        requestedCameraResolution,
                        sensorAspect
                );
                FrameRatePlan frameRatePlan = resolveFrameRate(
                        id,
                        candidate,
                        candidateMap,
                        candidateSizes,
                        regularPair
                );
                CameraCandidate cameraCandidate = new CameraCandidate(
                        id,
                        candidate,
                        candidateSizes,
                        regularPair,
                        frameRatePlan
                );
                diagnostics.log("camera candidate accepted: id=" + id
                        + ", facing=" + facing
                        + ", flashAvailable=" + hasFlashUnit(candidate)
                        + ", fps=" + frameRatePlan.frameRate.getValue()
                        + ", preview=" + frameRatePlan.outputPair.preview
                        + ", recording=" + frameRatePlan.outputPair.recording);
                if (fallbackCandidate == null
                        || isPreferredCameraCandidate(
                                cameraCandidate,
                                fallbackCandidate,
                                facing
                        )) {
                    fallbackCandidate = cameraCandidate;
                }
                if (effectiveRequestedFrameRate() == RoundVideoSession.FrameRate.FPS_30
                        || frameRatePlan.frameRate.getValue() >= effectiveRequestedFrameRate().getValue()) {
                    if (selectedCandidate == null
                            || isPreferredCameraCandidate(
                                    cameraCandidate,
                                    selectedCandidate,
                                    facing
                            )) {
                        selectedCandidate = cameraCandidate;
                    }
                }
            } catch (RuntimeException e) {
                diagnostics.log("camera candidate rejected: id=" + id
                        + ", reason=" + e);
            }
        }
        if (selectedCandidate == null) selectedCandidate = fallbackCandidate;
        if (selectedCandidate == null) {
            throw new IllegalStateException("Requested camera is not available");
        }
        applyCandidateSelection(selectedCandidate, facing, false);
        logCameraConfigurationOnce(facing, cameraId, characteristics, selectedCandidate.sizes);
        cacheSelection(captureSelection());
    }

    private void applyCandidateSelection(
            @NonNull CameraCandidate selectedCandidate,
            @NonNull RoundVideoSession.CameraFacing facing,
            boolean separateUltrawide
    ) throws CameraAccessException {
        String selectedId = selectedCandidate.id;
        CameraCharacteristics selectedCharacteristics = selectedCandidate.characteristics;
        OutputPair regularPair = selectedCandidate.regularPair;
        FrameRatePlan frameRatePlan = selectedCandidate.frameRatePlan;
        OutputPair pair = frameRatePlan.outputPair;
        cameraId = selectedId;
        selectedFacing = facing;
        characteristics = selectedCharacteristics;
        activeFrameRate = frameRatePlan.frameRate;
        activeFpsRange = frameRatePlan.fpsRange;
        activeHighSpeed = frameRatePlan.highSpeed;
        activeFrameDivisor = frameRatePlan.frameDivisor;
        frameRateFallbackAttempted = false;
        regularFallbackPair = regularPair;
        resetCaptureFpsMeasurement();
        previewSize = pair.preview;
        recordingSize = pair.recording;
        sourceCropSize = pair.cropSize;
        activeCameraResolution = pair.cameraResolution;
        if (frameRatePlan.highSpeed) {
            maximumZoomRatio = Math.max(1f, readMaximumZoomRatio(selectedCharacteristics));
            minimumZoomRatio = 1f;
            usingSeparateUltrawide = false;
            ultrawideAvailable = false;
            backUltrawideCameraId = null;
        } else {
            maximumZoomRatio = readMaximumZoomRatio(selectedCharacteristics);
            minimumZoomRatio = readMinimumZoomRatio(selectedCharacteristics);
        }
        if (!frameRatePlan.highSpeed && facing == RoundVideoSession.CameraFacing.BACK && !separateUltrawide) {
            backMainCameraId = selectedId;
            backMainMinZoomRatio = minimumZoomRatio;
            backMainMaxZoomRatio = maximumZoomRatio;
            backUltrawideCameraId = null;
            usingSeparateUltrawide = false;
            if (minimumZoomRatio < 0.95f) {
                ultrawideAvailable = true;
            } else {
                backUltrawideCameraId = discoverBackUltrawideFallbackId(selectedId, selectedCharacteristics);
                ultrawideAvailable = backUltrawideCameraId != null;
                if (ultrawideAvailable) {
                    minimumZoomRatio = 0.5f;
                }
            }
        } else if (separateUltrawide) {
            usingSeparateUltrawide = true;
            ultrawideAvailable = true;
            minimumZoomRatio = 0.5f;
            maximumZoomRatio = Math.max(maximumZoomRatio, backMainMaxZoomRatio);
        } else {
            usingSeparateUltrawide = false;
            ultrawideAvailable = minimumZoomRatio < 0.95f;
        }
        long previewMinFrameDurationNs = getMinimumFrameDurationNs(
                selectedCharacteristics,
                previewSize
        );
        long recordingMinFrameDurationNs = getMinimumFrameDurationNs(
                selectedCharacteristics,
                recordingSize
        );
        diagnostics.log("camera outputs selected: output=" + outputSize + "x" + outputSize
                + ", id=" + selectedId
                + ", cameraMode=" + activeCameraResolution
                + (activeCameraResolution != requestedCameraResolution
                ? " (fallback from " + requestedCameraResolution + ")" : "")
                + ", crop=" + sourceCropSize
                + ", preview=" + previewSize
                + ", recording=" + recordingSize
                + ", zoom=" + minimumZoomRatio + ".." + maximumZoomRatio
                + ", ultrawide=" + ultrawideAvailable
                + ", previewMinFrameDurationNs=" + previewMinFrameDurationNs
                + ", recordingMinFrameDurationNs=" + recordingMinFrameDurationNs
                + ", fps=" + activeFrameRate.getValue()
                + ", fpsRange=" + activeFpsRange
                + ", timestampSource="
                + (isCameraTimestampRealtime() ? "REALTIME" : "UNKNOWN")
                + (activeFrameRate != requestedFrameRate
                ? " (fallback from " + requestedFrameRate.getValue() + ")" : ""));
    }

    @Nullable
    private String discoverBackUltrawideFallbackId(
            @NonNull String mainId,
            @NonNull CameraCharacteristics mainCharacteristics
    ) throws CameraAccessException {
        float[] mainFocals = mainCharacteristics.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
        float mainFocal = (mainFocals != null && mainFocals.length > 0) ? mainFocals[0] : 0f;
        if (mainFocal <= 0f) return null;
        String bestId = null;
        float shortestFocal = mainFocal * 0.78f;
        for (String id : cameraManager.getCameraIdList()) {
            if (id.equals(mainId)) continue;
            CameraCharacteristics candidate = cameraManager.getCameraCharacteristics(id);
            Integer candidateFacing = candidate.get(CameraCharacteristics.LENS_FACING);
            if (candidateFacing == null || candidateFacing != CameraCharacteristics.LENS_FACING_BACK) continue;
            StreamConfigurationMap map = candidate.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            if (map == null || map.getOutputSizes(SurfaceTexture.class) == null) continue;
            float[] focals = candidate.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
            if (focals != null && focals.length > 0 && focals[0] > 0f && focals[0] < shortestFocal) {
                shortestFocal = focals[0];
                bestId = id;
            }
        }
        return bestId;
    }

    private void switchBackUltrawideCamera(boolean wantUltrawide) {
        if (!active || stopping || switchingCamera
                || activeFacing != RoundVideoSession.CameraFacing.BACK) {
            return;
        }
        if (opening || reopenAfterCameraClose) {
            pendingBackUltrawideTarget = wantUltrawide;
            return;
        }
        if (usingSeparateUltrawide == wantUltrawide) {
            return;
        }
        String targetId = wantUltrawide ? backUltrawideCameraId : backMainCameraId;
        if (targetId == null) return;
        try {
            CameraCharacteristics candidate = cameraManager.getCameraCharacteristics(targetId);
            StreamConfigurationMap map = candidate.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Size[] sizes = map == null ? null : map.getOutputSizes(SurfaceTexture.class);
            if (sizes == null || sizes.length == 0) return;
            OutputPair regularPair = chooseOutputPair(
                    sizes,
                    outputResolution,
                    requestedCameraResolution,
                    readSensorAspectRatio(candidate)
            );
            FrameRatePlan plan = resolveFrameRate(targetId, candidate, map, sizes, regularPair);
            CameraCandidate targetCandidate = new CameraCandidate(targetId, candidate, sizes, regularPair, plan);
            if (glProcessor != null) {
                glProcessor.beginCameraSwitch(RoundVideoSession.CameraFacing.BACK, RoundVideoSession.CameraFacing.BACK);
            }
            applyCandidateSelection(targetCandidate, RoundVideoSession.CameraFacing.BACK, wantUltrawide);
            if (glProcessor != null) {
                glProcessor.updateInputConfiguration(
                        recordingSize,
                        sourceCropSize,
                        isCameraTimestampRealtime()
                );
                recordingSurface = glProcessor.getCameraSurface();
            }
            overrideCameraSelection = true;
            disableWarmSwitch("switching back ultrawide module", null);
            closeCaptureSession();
            CameraDevice device = cameraDevice;
            cameraDevice = null;
            opening = false;
            if (device != null) {
                reopenAfterCameraClose = true;
                device.close();
            } else {
                openCameraIfReady();
            }
        } catch (Exception e) {
            diagnostics.error("failed to switch back ultrawide module", e);
        }
    }

    @Nullable
    private CameraSelection selectionForFacing(@NonNull RoundVideoSession.CameraFacing facing) {
        return facing == RoundVideoSession.CameraFacing.FRONT
                ? frontSelection
                : backSelection;
    }

    private void cacheSelection(@NonNull CameraSelection selection) {
        if (selection.facing == RoundVideoSession.CameraFacing.FRONT) {
            frontSelection = selection;
        } else {
            backSelection = selection;
        }
    }

    @NonNull
    private CameraSelection captureSelection() {
        return new CameraSelection(
                cameraId,
                selectedFacing,
                characteristics,
                previewSize,
                recordingSize,
                sourceCropSize,
                activeCameraResolution,
                activeFrameRate,
                activeFpsRange,
                regularFallbackPair,
                minimumZoomRatio,
                maximumZoomRatio,
                ultrawideAvailable,
                activeHighSpeed,
                activeFrameDivisor
        );
    }

    private void applySelection(@NonNull CameraSelection selection) {
        cameraId = selection.id;
        selectedFacing = selection.facing;
        characteristics = selection.characteristics;
        previewSize = selection.previewSize;
        recordingSize = selection.recordingSize;
        sourceCropSize = selection.sourceCropSize;
        activeCameraResolution = selection.cameraResolution;
        activeFrameRate = selection.frameRate;
        activeFpsRange = selection.fpsRange;
        activeHighSpeed = selection.highSpeed;
        activeFrameDivisor = selection.frameDivisor;
        regularFallbackPair = selection.regularFallbackPair;
        minimumZoomRatio = selection.minimumZoomRatio;
        maximumZoomRatio = selection.maximumZoomRatio;
        ultrawideAvailable = selection.ultrawideAvailable;
        frameRateFallbackAttempted = false;
        resetCaptureFpsMeasurement();
    }

    private void prepareWarmSwitchSupport() {
        if (warmSwitchDisabled) {
            return;
        }
        if (warmSwitchSupported) {
            dualActiveMode = true;
            return;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            warmSwitchDisabled = true;
            diagnostics.log("camera warm-switch capability: supported=false, reason=API<30");
            return;
        }
        CameraSelection initial = captureSelection();
        RoundVideoSession.CameraFacing otherFacing = initial.facing
                == RoundVideoSession.CameraFacing.FRONT
                ? RoundVideoSession.CameraFacing.BACK
                : RoundVideoSession.CameraFacing.FRONT;
        try {
            selectCameraAndSizes(otherFacing);
            CameraSelection other = captureSelection();
            warmSwitchSupported = isConcurrentPair(initial.id, other.id);
            if (warmSwitchSupported && (isMultiLensLogicalUltrawide(initial) || isMultiLensLogicalUltrawide(other))) {
                warmSwitchSupported = false;
                diagnostics.log("camera dual-active capability disabled: multi-lens back camera needs free ISP pipelines for 0.6x/tele lens switching");
            }
            if (warmSwitchSupported && !isDualConfigurationCompatible(initial, other)) {
                warmSwitchSupported = false;
                diagnostics.log("camera dual-active capability rejected: incompatible frame rate, "
                        + "first=" + initial.recordingSize + "/" + initial.sourceCropSize
                        + ", second=" + other.recordingSize + "/" + other.sourceCropSize
                        + ", firstFps=" + initial.frameRate.getValue()
                        + ", secondFps=" + other.frameRate.getValue());
            }
            if (!warmSwitchSupported) warmSwitchDisabled = true;
            dualActiveMode = warmSwitchSupported;
            diagnostics.log("camera dual-active capability: supported="
                    + warmSwitchSupported
                    + ", pair=" + initial.id + "+" + other.id
                    + (warmSwitchSupported ? "" : ", reason=pair not advertised"));
        } catch (Exception e) {
            warmSwitchDisabled = true;
            diagnostics.log("camera warm-switch capability unavailable: " + e);
        } finally {
            applySelection(initial);
        }
    }

    private static boolean isDualConfigurationCompatible(
            @NonNull CameraSelection first,
            @NonNull CameraSelection second
    ) {
        return first.frameRate == second.frameRate && !first.highSpeed && !second.highSpeed;
    }

    private static boolean isMultiLensLogicalUltrawide(@NonNull CameraSelection selection) {
        return selection.facing == RoundVideoSession.CameraFacing.BACK
                && isMultiLensLogicalUltrawide(selection.characteristics, selection.minimumZoomRatio);
    }

    private static boolean isMultiLensLogicalUltrawide(
            @Nullable CameraCharacteristics characteristics,
            float minZoom
    ) {
        if (characteristics == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return minZoom < 0.95f;
        }
        Set<String> physicalIds = characteristics.getPhysicalCameraIds();
        return minZoom < 0.95f && physicalIds != null && physicalIds.size() >= 2;
    }

    private boolean isConcurrentPair(@NonNull String first, @NonNull String second)
            throws CameraAccessException {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false;
        Set<Set<String>> concurrentSets = cameraManager.getConcurrentCameraIds();
        for (Set<String> ids : concurrentSets) {
            if (ids.contains(first) && ids.contains(second)) return true;
        }
        return false;
    }

    private void resolveSessionFrameRatePolicy() throws CameraAccessException {
        if (frameRatePolicyResolved) return;
        frameRatePolicyResolved = true;
        if (requestedFrameRate == RoundVideoSession.FrameRate.FPS_30) return;
        int frontMax = probeMaxFpsForFacing(RoundVideoSession.CameraFacing.FRONT, requestedFrameRate.getValue());
        int backMax = probeMaxFpsForFacing(RoundVideoSession.CameraFacing.BACK, requestedFrameRate.getValue());
        diagnostics.log("high-fps session capability: frontMax=" + frontMax
                + ", backMax=" + backMax
                + ", requested=" + requestedFrameRate.name()
                + ", selected=per camera + software pacing");
    }

    private RoundVideoSession.FrameRate effectiveRequestedFrameRate() {
        if (force30Fps) {
            return RoundVideoSession.FrameRate.FPS_30;
        }
        if (forceMax60Fps && requestedFrameRate.getValue() > 60) {
            return RoundVideoSession.FrameRate.FPS_60;
        }
        return requestedFrameRate;
    }

    private int resolveMaxSessionEncoderFps() {
        if (force30Fps || requestedFrameRate == RoundVideoSession.FrameRate.FPS_30) {
            return 30;
        }
        int maxRequested = forceMax60Fps ? 60 : requestedFrameRate.getValue();
        int best = activeFrameRate != null ? activeFrameRate.getValue() : 30;
        try {
            best = Math.max(best, probeMaxFpsForFacing(RoundVideoSession.CameraFacing.FRONT, maxRequested));
            best = Math.max(best, probeMaxFpsForFacing(RoundVideoSession.CameraFacing.BACK, maxRequested));
        } catch (CameraAccessException | RuntimeException ignore) {
        }
        return Math.min(maxRequested, Math.max(60, best));
    }

    private int probeMaxFpsForFacing(
            @NonNull RoundVideoSession.CameraFacing facing,
            int maxRequested
    ) throws CameraAccessException {
        CameraSelection cached = selectionForFacing(facing);
        if (cached != null && cached.frameRate.getValue() <= maxRequested) {
            return cached.frameRate.getValue();
        }
        int requiredFacing = facing == RoundVideoSession.CameraFacing.FRONT
                ? CameraCharacteristics.LENS_FACING_FRONT
                : CameraCharacteristics.LENS_FACING_BACK;
        int bestFps = 30;
        for (String id : cameraManager.getCameraIdList()) {
            CameraCharacteristics candidate = cameraManager.getCameraCharacteristics(id);
            Integer candidateFacing = candidate.get(CameraCharacteristics.LENS_FACING);
            if (candidateFacing == null || candidateFacing != requiredFacing) continue;
            StreamConfigurationMap map = candidate.get(
                    CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP
            );
            if (map == null) continue;
            Size[] sizes = map.getOutputSizes(SurfaceTexture.class);
            if (sizes == null || sizes.length == 0) continue;
            try {
                OutputPair regularPair = chooseOutputPair(
                        sizes,
                        outputResolution,
                        requestedCameraResolution,
                        readSensorAspectRatio(candidate)
                );
                int achieved = resolveFrameRate(id, candidate, map, sizes, regularPair)
                        .frameRate.getValue();
                if (achieved <= maxRequested && achieved > bestFps) {
                    bestFps = achieved;
                }
            } catch (RuntimeException ignore) {
            }
        }
        return bestFps;
    }

    private static float readMinimumZoomRatio(@Nullable CameraCharacteristics cameraCharacteristics) {
        if (cameraCharacteristics == null) return 1f;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Range<Float> range = cameraCharacteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
            if (range != null && range.getLower() > 0f && range.getLower() < 1f) {
                return clamp(range.getLower(), 0.4f, 1f);
            }
        }
        return 1f;
    }

    private float readMaximumZoomRatio(@NonNull CameraCharacteristics cameraCharacteristics) {
        float maximum = 1f;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Range<Float> range = cameraCharacteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
            if (range != null) maximum = range.getUpper();
        } else {
            Float value = cameraCharacteristics.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM);
            if (value != null) maximum = value;
        }
        return clamp(maximum, 1f, MAXIMUM_UI_ZOOM_RATIO);
    }

    private boolean isTorchAvailable() {
        return activeFacing == RoundVideoSession.CameraFacing.BACK
                && characteristics != null
                && hasFlashUnit(characteristics);
    }

    private boolean isCameraTimestampRealtime() {
        return isCameraTimestampRealtime(characteristics);
    }

    private static boolean isCameraTimestampRealtime(
            @Nullable CameraCharacteristics cameraCharacteristics
    ) {
        if (cameraCharacteristics == null) return false;
        Integer source = cameraCharacteristics.get(
                CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE
        );
        return source != null
                && source == CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME;
    }

    private static boolean isPreferredCameraCandidate(
            @NonNull CameraCandidate candidate,
            @NonNull CameraCandidate current,
            @NonNull RoundVideoSession.CameraFacing facing
    ) {
        if (facing == RoundVideoSession.CameraFacing.BACK) {
            boolean candFlash = hasFlashUnit(candidate.characteristics);
            boolean currFlash = hasFlashUnit(current.characteristics);
            if (candFlash != currFlash) return candFlash;
        }
        int candFps = candidate.frameRatePlan.frameRate.getValue();
        int currFps = current.frameRatePlan.frameRate.getValue();
        if (candFps != currFps) return candFps > currFps;
        if (candidate.frameRatePlan.highSpeed != current.frameRatePlan.highSpeed) {
            return !candidate.frameRatePlan.highSpeed;
        }
        if (facing == RoundVideoSession.CameraFacing.BACK) {
            boolean candUltra = readMinimumZoomRatio(candidate.characteristics) < 0.95f;
            boolean currUltra = readMinimumZoomRatio(current.characteristics) < 0.95f;
            if (candUltra != currUltra) return candUltra;
        }
        return false;
    }

    private static boolean hasFlashUnit(@NonNull CameraCharacteristics characteristics) {
        return Boolean.TRUE.equals(
                characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE)
        );
    }

    private static void applyStabilization(
            @NonNull CaptureRequest.Builder builder,
            @Nullable CameraCharacteristics cameraCharacteristics,
            boolean highSpeed
    ) {
        if (cameraCharacteristics == null) return;
        int[] ois = cameraCharacteristics.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION);
        boolean hasOis = contains(ois, CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON);
        if (highSpeed) {
            if (hasOis) {
                builder.set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON);
                builder.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF);
            }
            return;
        }
        if (!app.exteraless.chats.ChatsConfig.cameraStabilization.Bool()) {
            if (hasOis) {
                builder.set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON);
                builder.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF);
            } else {
                builder.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF);
            }
            return;
        }
        int[] eis = cameraCharacteristics.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && contains(eis, CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION)) {
            builder.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION);
            builder.set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                    hasOis ? CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON : CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF);
            return;
        }
        if (contains(eis, CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON)) {
            builder.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON);
            builder.set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                    hasOis ? CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON : CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF);
            return;
        }
        if (hasOis) {
            builder.set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON);
            builder.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF);
        }
    }

    private void setContinuousVideoAf(@NonNull CaptureRequest.Builder builder) {
        setContinuousVideoAf(builder, characteristics);
    }

    private static void setContinuousVideoAf(
            @NonNull CaptureRequest.Builder builder,
            @Nullable CameraCharacteristics cameraCharacteristics
    ) {
        int[] modes = cameraCharacteristics == null
                ? null
                : cameraCharacteristics.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
        if (contains(modes, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)) {
            builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
        }
    }

    @NonNull
    private FrameRatePlan resolveFrameRate(
            @NonNull String id,
            @NonNull CameraCharacteristics cameraCharacteristics,
            @NonNull StreamConfigurationMap map,
            @NonNull Size[] sizes,
            @NonNull OutputPair regularPair
    ) {
        Range<Integer>[] ranges = cameraCharacteristics.get(
                CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES
        );
        final float sensorAspectRatio = readSensorAspectRatio(cameraCharacteristics);
        final boolean preferVariableHighFps = isMultiLensLogicalUltrawide(
                cameraCharacteristics,
                readMinimumZoomRatio(cameraCharacteristics)
        );
        RoundVideoSession.FrameRate effectiveRequest = effectiveRequestedFrameRate();
        if (effectiveRequest == RoundVideoSession.FrameRate.FPS_30) {
            Range<Integer> range = findBestFpsRange(ranges, 30, false);
            diagnostics.log("fps selection: id=" + id
                    + ", requested=" + requestedFrameRate.getValue()
                    + ", mode=REGULAR, range=" + range
                    + (requestedFrameRate != RoundVideoSession.FrameRate.FPS_30 ? ", reason=fallback to 30 fps" : ""));
            return new FrameRatePlan(
                    RoundVideoSession.FrameRate.FPS_30,
                    range,
                    regularPair
            );
        }
        if (effectiveRequest.isMaxAuto()) {
            FrameRatePlan regular120 = tryRegularFrameRatePlan(
                    id, ranges, map, sizes, 120, RoundVideoSession.FrameRate.FPS_120,
                    sensorAspectRatio, preferVariableHighFps
            );
            if (regular120 != null) return regular120;
            FrameRatePlan regular60 = tryRegularFrameRatePlan(
                    id, ranges, map, sizes, 60, RoundVideoSession.FrameRate.FPS_60,
                    sensorAspectRatio, preferVariableHighFps
            );
            if (regular60 != null) return regular60;
            FrameRatePlan unadvertised60 = tryUnadvertised60FpsPlan(id, map, sizes, sensorAspectRatio);
            if (unadvertised60 != null) return unadvertised60;
            FrameRatePlan highSpeed60 = resolveHighSpeedFrameRatePlan(
                    id, map, 60, RoundVideoSession.FrameRate.FPS_60, sensorAspectRatio
            );
            if (highSpeed60 != null) return highSpeed60;
            FrameRatePlan highSpeed120 = resolveHighSpeedFrameRatePlan(
                    id, map, 120, RoundVideoSession.FrameRate.FPS_120, sensorAspectRatio
            );
            if (highSpeed120 != null) return highSpeed120;
        } else {
            final int[] candidateTargets;
            if (effectiveRequest.getValue() >= 240) {
                candidateTargets = new int[]{240, 120, 60};
            } else if (effectiveRequest.getValue() >= 120) {
                candidateTargets = new int[]{120, 60};
            } else {
                candidateTargets = new int[]{60};
            }
            for (int targetFps : candidateTargets) {
                RoundVideoSession.FrameRate rateEnum = targetFps >= 240
                        ? RoundVideoSession.FrameRate.FPS_240
                        : targetFps >= 120
                        ? RoundVideoSession.FrameRate.FPS_120
                        : RoundVideoSession.FrameRate.FPS_60;
                FrameRatePlan regularPlan = tryRegularFrameRatePlan(
                        id, ranges, map, sizes, targetFps, rateEnum,
                        sensorAspectRatio, preferVariableHighFps
                );
                if (regularPlan != null) {
                    return regularPlan;
                }
                if (targetFps == 60) {
                    FrameRatePlan unadvertised60 = tryUnadvertised60FpsPlan(id, map, sizes, sensorAspectRatio);
                    if (unadvertised60 != null) {
                        return unadvertised60;
                    }
                }
                FrameRatePlan highSpeedPlan = resolveHighSpeedFrameRatePlan(id, map, targetFps, rateEnum, sensorAspectRatio);
                if (highSpeedPlan != null) {
                    return highSpeedPlan;
                }
            }
        }
        Range<Integer> fallbackRange = findBestFpsRange(ranges, 30, false);
        diagnostics.log("fps selection: id=" + id
                + ", requested=" + effectiveRequest.getValue()
                + ", fallback=30, range=" + fallbackRange);
        return new FrameRatePlan(
                RoundVideoSession.FrameRate.FPS_30,
                fallbackRange,
                regularPair
        );
    }

    @Nullable
    private FrameRatePlan tryRegularFrameRatePlan(
            @NonNull String id,
            @Nullable Range<Integer>[] ranges,
            @NonNull StreamConfigurationMap map,
            @NonNull Size[] sizes,
            int targetFps,
            @NonNull RoundVideoSession.FrameRate rateEnum,
            float sensorAspectRatio,
            boolean preferVariableHighFps
    ) {
        Range<Integer> normalRange = findBestFpsRange(ranges, targetFps, preferVariableHighFps);
        if (normalRange != null) {
            Size[] fastSizes = filterSizesForFrameRate(map, sizes, targetFps);
            try {
                OutputPair pair = chooseOutputPair(
                        fastSizes,
                        outputResolution,
                        requestedCameraResolution,
                        sensorAspectRatio
                );
                diagnostics.log("fps selection: id=" + id
                        + ", requested=" + targetFps
                        + ", mode=REGULAR, range=" + normalRange
                        + ", compatibleSizes=" + Arrays.toString(fastSizes));
                return new FrameRatePlan(rateEnum, normalRange, pair);
            } catch (RuntimeException e) {
                diagnostics.log("fps selection: id=" + id
                        + ", regular " + targetFps + " fps rejected: no compatible output pair"
                        + ", compatibleSizes=" + Arrays.toString(fastSizes));
            }
        } else {
            diagnostics.log("fps selection: id=" + id
                    + ", regular " + targetFps + " fps rejected: advertisedRanges="
                    + Arrays.toString(ranges));
        }
        return null;
    }

    @Nullable
    private FrameRatePlan tryUnadvertised60FpsPlan(
            @NonNull String id,
            @NonNull StreamConfigurationMap map,
            @NonNull Size[] sizes,
            float sensorAspectRatio
    ) {
        Size[] fastSizes = filterSizesForFrameRate(map, sizes, 60);
        if (fastSizes.length == 0) {
            return null;
        }
        try {
            OutputPair pair = chooseOutputPair(
                    fastSizes,
                    outputResolution,
                    requestedCameraResolution,
                    sensorAspectRatio
            );
            Range<Integer> unadvertisedRange = Range.create(60, 60);
            diagnostics.log("fps selection: id=" + id
                    + ", requested=60, mode=UNADVERTISED_REGULAR"
                    + ", range=" + unadvertisedRange
                    + ", compatibleSizes=" + Arrays.toString(fastSizes));
            return new FrameRatePlan(
                    RoundVideoSession.FrameRate.FPS_60,
                    unadvertisedRange,
                    pair
            );
        } catch (RuntimeException e) {
            diagnostics.log("fps selection: id=" + id
                    + ", unadvertised regular 60 fps rejected: no compatible output pair"
                    + ", compatibleSizes=" + Arrays.toString(fastSizes));
            return null;
        }
    }

    private static boolean supportsFrameDuration(
            @NonNull StreamConfigurationMap map,
            @NonNull Size size,
            int targetFps
    ) {
        long minimumDurationNs = map.getOutputMinFrameDuration(SurfaceTexture.class, size);
        return minimumDurationNs <= 0L
                || minimumDurationNs <= (1_000_000_000L / targetFps) * 102L / 100L;
    }

    private static long getMinimumFrameDurationNs(
            @NonNull CameraCharacteristics cameraCharacteristics,
            @NonNull Size size
    ) {
        StreamConfigurationMap map = cameraCharacteristics.get(
                CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP
        );
        if (map == null) return -1L;
        try {
            return map.getOutputMinFrameDuration(SurfaceTexture.class, size);
        } catch (RuntimeException e) {
            return -1L;
        }
    }

    private void setPreferredFps(
            @NonNull CaptureRequest.Builder builder,
            boolean logConfiguration
    ) {
        if (activeFpsRange != null) {
            builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, activeFpsRange);
            if (logConfiguration) {
                diagnostics.log("capture FPS range selected: " + activeFpsRange);
            }
        } else if (logConfiguration) {
            diagnostics.log("capture FPS range unavailable; HAL default will be used");
        }
    }

    private void fallbackTo30Fps(
            @NonNull String reason,
            @Nullable Exception error
    ) {
        if (recorder != null && recorder.isStarted()) {
            reportError(new IllegalStateException(
                    "Unable to apply frame-rate fallback after recording started: " + reason,
                    error
            ));
            return;
        }
        if (activeFrameRate != null && activeFrameRate.getValue() > 60 && !forceMax60Fps) {
            forceMax60Fps = true;
            closeCaptureSession();
            frontSelection = null;
            backSelection = null;
            disableWarmSwitch("120 fps fallback changed stream configuration", error);
            try {
                selectCameraAndSizes(selectedFacing != null ? selectedFacing : requestedFacing);
                if (activeFrameRate == RoundVideoSession.FrameRate.FPS_60) {
                    SurfaceTexture previewTexture = previewView.getSurfaceTexture();
                    if (previewTexture != null && !glPreviewEnabled) {
                        previewTexture.setDefaultBufferSize(previewSize.getWidth(), previewSize.getHeight());
                    }
                    if (glProcessor != null) {
                        glProcessor.updateInputConfiguration(recordingSize, sourceCropSize, isCameraTimestampRealtime());
                        recordingSurface = glProcessor.getCameraSurface();
                    }
                    diagnostics.log("120 fps fallback to 60 fps: reason=" + reason
                            + ", preview=" + previewSize
                            + ", recording=" + recordingSize
                            + ", fpsRange=" + activeFpsRange);
                    Handler handler = cameraHandler;
                    if (active && handler != null) handler.post(this::createCaptureSession);
                    return;
                }
            } catch (Exception fallbackError) {
                diagnostics.log("120 -> 60 fps fallback failed (" + fallbackError + "), dropping to 30 fps");
            }
        }
        if (frameRateFallbackAttempted) {
            reportError(error != null
                    ? error
                    : new IllegalStateException("30 fps fallback session failed"));
            return;
        }
        frameRateFallbackAttempted = true;
        force30Fps = true;
        closeCaptureSession();
        OutputPair pair = regularFallbackPair;
        if (pair == null) {
            reportError(new IllegalStateException("Regular camera fallback is unavailable", error));
            return;
        }
        activeFrameRate = RoundVideoSession.FrameRate.FPS_30;
        activeHighSpeed = false;
        activeFrameDivisor = 1;
        Range<Integer>[] ranges = characteristics == null
                ? null
                : characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
        activeFpsRange = findBestFpsRange(ranges, 30, false);
        previewSize = pair.preview;
        recordingSize = pair.recording;
        sourceCropSize = pair.cropSize;
        activeCameraResolution = pair.cameraResolution;
        frontSelection = null;
        backSelection = null;
        encoderFrameRate = 0;
        glPreviewEnabled = false;
        disableWarmSwitch("frame-rate fallback changed stream configuration", error);
        SurfaceTexture previewTexture = previewView.getSurfaceTexture();
        if (previewTexture != null) {
            previewTexture.setDefaultBufferSize(previewSize.getWidth(), previewSize.getHeight());
        }
        if (glProcessor != null) {
            glProcessor.stop();
            glProcessor = null;
        }
        if (recorder != null) {
            recorder.stop();
            recorder = null;
        }
        recordingSurface = null;
        try {
            createRecordingPipeline();
        } catch (Exception pipelineError) {
            reportError(pipelineError);
            return;
        }
        resetCaptureFpsMeasurement();
        diagnostics.log("60 fps fallback: reason=" + reason
                + (error == null ? "" : ", error=" + error)
                + ", preview=" + previewSize
                + ", recording=" + recordingSize
                + ", crop=" + sourceCropSize
                + ", fpsRange=" + activeFpsRange);
        Handler handler = cameraHandler;
        if (active && handler != null) handler.post(this::createCaptureSession);
    }

    /**
     * Picks the AE target range for the requested frame rate. A range topping out at the target
     * with the lowest lower bound is preferred, so auto exposure lengthens the exposure in low
     * light instead of underexposing at a locked rate. Weak front sensors often advertise only
     * [10,30]-like ranges besides a locked [30,30], so at 30 fps any lower bound is accepted;
     * at higher rates the range may drop only to half of the target. The narrowest range
     * containing the target is only the fallback.
     */
    @Nullable
    private FrameRatePlan resolveHighSpeedFrameRatePlan(
            @NonNull String id,
            @NonNull StreamConfigurationMap map,
            int targetFps,
            @NonNull RoundVideoSession.FrameRate rateEnum,
            float sensorAspectRatio
    ) {
        try {
            Range<Integer>[] highSpeedRanges = map.getHighSpeedVideoFpsRanges();
            if (highSpeedRanges == null || highSpeedRanges.length == 0) return null;
            Range<Integer> bestRange = null;
            for (Range<Integer> range : highSpeedRanges) {
                if (range.getLower().equals(range.getUpper())
                        && range.getUpper() >= targetFps
                        && range.getUpper() % targetFps == 0
                        && (bestRange == null || range.getUpper() < bestRange.getUpper())) {
                    bestRange = range;
                }
            }
            if (bestRange == null) {
                for (Range<Integer> range : highSpeedRanges) {
                    if (range.getUpper() >= targetFps
                            && range.getUpper() % targetFps == 0
                            && (bestRange == null
                            || range.getUpper() < bestRange.getUpper()
                            || range.getUpper().equals(bestRange.getUpper())
                            && range.getLower() > bestRange.getLower())) {
                        bestRange = range;
                    }
                }
            }
            if (bestRange == null) return null;
            Size[] highSpeedSizes = map.getHighSpeedVideoSizesFor(bestRange);
            if (highSpeedSizes == null || highSpeedSizes.length == 0) {
                highSpeedSizes = map.getHighSpeedVideoSizes();
            }
            if (highSpeedSizes == null || highSpeedSizes.length == 0) return null;
            OutputPair pair = chooseOutputPair(
                    highSpeedSizes,
                    outputResolution,
                    requestedCameraResolution,
                    sensorAspectRatio
            );
            int divisor = bestRange.getUpper() / targetFps;
            diagnostics.log("fps selection: id=" + id
                    + ", requested=" + targetFps
                    + ", mode=HIGH_SPEED, range=" + bestRange
                    + ", frameDivisor=" + divisor
                    + ", preview=" + pair.preview
                    + ", recording=" + pair.recording
                    + ", highSpeedSizes=" + Arrays.toString(highSpeedSizes));
            return new FrameRatePlan(
                    rateEnum,
                    bestRange,
                    pair,
                    true,
                    divisor
            );
        } catch (RuntimeException e) {
            diagnostics.log("fps selection: id=" + id
                    + ", high-speed probe failed: " + e);
            return null;
        }
    }

    private static Range<Integer> findBestFpsRange(
            @Nullable Range<Integer>[] ranges,
            int targetFps,
            boolean preferVariable
    ) {
        if (ranges == null) return null;
        int minHighLower = targetFps / 2;
        Range<Integer> locked = null;
        Range<Integer> preferred30 = null;
        Range<Integer> variableHigh = null;
        Range<Integer> narrowest = null;
        for (Range<Integer> range : ranges) {
            if (!range.contains(targetFps)) continue;
            if (range.getLower() == targetFps && range.getUpper() == targetFps) {
                locked = range;
            }
            if (targetFps == 30) {
                if (range.getUpper() == 30
                        && range.getLower() >= 24
                        && (preferred30 == null || range.getLower() < preferred30.getLower())) {
                    preferred30 = range;
                }
            } else if (range.getUpper() == targetFps
                    && range.getLower() >= minHighLower
                    && (variableHigh == null || range.getLower() > variableHigh.getLower())) {
                variableHigh = range;
            }
            if (narrowest == null
                    || range.getLower() > narrowest.getLower()
                    || range.getLower().equals(narrowest.getLower())
                    && range.getUpper() < narrowest.getUpper()) {
                narrowest = range;
            }
        }
        if (targetFps == 30) {
            return preferred30 != null ? preferred30 : (locked != null ? locked : narrowest);
        }
        if (preferVariable && variableHigh != null) {
            return variableHigh;
        }
        if (locked != null) {
            return locked;
        }
        return variableHigh != null ? variableHigh : narrowest;
    }

    @NonNull
    private static Size[] filterSizesForFrameRate(
            @NonNull StreamConfigurationMap map,
            @NonNull Size[] sizes,
            int targetFps
    ) {
        ArrayList<Size> result = new ArrayList<>(sizes.length);
        for (Size size : sizes) {
            if (supportsFrameDuration(map, size, targetFps)) result.add(size);
        }
        return result.toArray(new Size[0]);
    }

    private void resetCaptureFpsMeasurement() {
        captureFpsFirstTimestampNs = 0L;
        captureFpsLastTimestampNs = 0L;
        captureFrames = 0L;
        captureLastCallbackNs = 0L;
        captureSensorIntervalCount = 0L;
        captureSensorIntervalTotalNs = 0L;
        captureSensorIntervalSquaredTotalNs = 0d;
        captureSensorIntervalMinimumNs = 0L;
        captureSensorIntervalMaximumNs = 0L;
        captureSensorGapsOver50Ms = 0L;
        captureSensorGapsOver100Ms = 0L;
        captureCallbackIntervalCount = 0L;
        captureCallbackIntervalTotalNs = 0L;
        captureCallbackIntervalMaximumNs = 0L;
    }

    private static float averageMs(long totalNs, long count) {
        return count == 0L ? 0f : totalNs / (float) count / 1_000_000f;
    }

    private static float nanosToMs(long valueNs) {
        return valueNs / 1_000_000f;
    }

    private static float standardDeviationMs(long totalNs, double squaredTotalNs, long count) {
        if (count == 0L) return 0f;
        double averageNs = totalNs / (double) count;
        double varianceNs = Math.max(0d, squaredTotalNs / count - averageNs * averageNs);
        return (float) (Math.sqrt(varianceNs) / 1_000_000d);
    }

    private void updatePreviewTransform() {
        if (!previewTransformEnabled) return;
        if (glPreviewEnabled) {
            previewView.setTransform(new Matrix());
            diagnostics.log("preview transform: GL output, identity matrix, view="
                    + previewView.getWidth() + "x" + previewView.getHeight());
            return;
        }
        Size size = recordingSize;
        if (size == null || previewView.getWidth() == 0 || previewView.getHeight() == 0) return;
        int cropSize = Math.min(sourceCropSize, Math.min(size.getWidth(), size.getHeight()));
        boolean swapped = isOutputRotationSwapped();
        float scaleX = (swapped ? size.getHeight() : size.getWidth()) / (float) cropSize;
        float scaleY = (swapped ? size.getWidth() : size.getHeight()) / (float) cropSize;
        float centerX = previewView.getWidth() * 0.5f;
        float centerY = previewView.getHeight() * 0.5f;
        Matrix matrix = new Matrix();
        matrix.setScale(scaleX, scaleY, centerX, centerY);
        previewView.setTransform(matrix);
        diagnostics.log("preview transform: view=" + previewView.getWidth() + "x"
                + previewView.getHeight()
                + ", source=" + size
                + ", crop=" + cropSize
                + ", axesSwapped=" + swapped
                + ", scale=" + scaleX + "x" + scaleY);
    }

    private boolean isOutputRotationSwapped() {
        if (characteristics == null || previewView.getDisplay() == null) return false;
        Integer sensorOrientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION);
        if (sensorOrientation == null) return false;
        int displayRotation = previewView.getDisplay().getRotation() * 90;
        int relativeRotation = (sensorOrientation - displayRotation + 360) % 360;
        return relativeRotation == 90 || relativeRotation == 270;
    }

    private void closeCameraAndSurfaces() {
        cancelCommonStartWait();
        opening = false;
        switchingCamera = false;
        reopenAfterCameraClose = false;
        warmSwitchRecoveryPending = false;
        retryCaptureSessionAfterStandbyClose = false;
        warmRecoveryActiveDevice = null;
        warmRecoveryStandbyDevice = null;
        previewTransformEnabled = false;
        notifySwitchCompletion = false;
        awaitingSwitchPreviewFrame = false;
        repeatingBuilder = null;
        torchVerificationPending = false;
        pendingWarmSwitchFacing = null;
        warmCameraOpening = false;
        closeCaptureSession();
        closeWarmCaptureSession();
        if (cameraDevice != null) {
            cameraDevice.close();
            cameraDevice = null;
        }
        CameraDevice warm = warmCameraDevice;
        warmCameraDevice = null;
        warmCameraSelection = null;
        if (warm != null) warm.close();
        CameraDevice closingStandby = closingStandbyDevice;
        closingStandbyDevice = null;
        if (closingStandby != null && closingStandby != warm) closingStandby.close();
        if (glProcessor != null) {
            glProcessor.stop();
            glProcessor = null;
        }
        if (previewSurface != null) {
            previewSurface.release();
            previewSurface = null;
        }
        recordingSurface = null;
        secondaryRecordingSurface = null;
        dualActiveMode = false;
        glPreviewEnabled = false;
        activeDualSessionConfigured = false;
        warmDualSessionConfigured = false;
        activeInputSecondary = false;
        usingSeparateUltrawide = false;
        pendingBackUltrawideTarget = null;
        overrideCameraSelection = false;
        force30Fps = false;
        forceMax60Fps = false;
        requestedZoomRatio = 1f;
    }

    private void closeCaptureSession() {
        if (captureSession != null) {
            captureSession.close();
            captureSession = null;
        }
        repeatingBuilder = null;
    }

    private void closeWarmCaptureSession() {
        if (warmCaptureSession != null) {
            warmCaptureSession.close();
            warmCaptureSession = null;
        }
        warmRepeatingBuilder = null;
        warmDualSessionConfigured = false;
    }

    private void reportError(@NonNull Exception error) {
        diagnostics.error("camera error", error);
        callback.onError(error);
    }

    /**
     * Losing the camera after recording started, for example on eviction when the host goes to
     * the background, ends only the active segment so the recorded part can still be previewed.
     */
    private void reportCameraLoss(@NonNull Exception error) {
        if (recorder == null || !recorder.isStarted()) {
            reportError(error);
            return;
        }
        diagnostics.error("camera lost while recording", error);
        callback.onSegmentInterrupted(error);
    }

    private void logCameraConfigurationOnce(
            @NonNull RoundVideoSession.CameraFacing facing,
            @NonNull String id,
            @NonNull CameraCharacteristics cameraCharacteristics,
            @NonNull Size[] sizes
    ) {
        if (facing == RoundVideoSession.CameraFacing.FRONT) {
            if (frontConfigurationLogged) return;
            frontConfigurationLogged = true;
        } else {
            if (backConfigurationLogged) return;
            backConfigurationLogged = true;
        }
        Integer hardwareLevel = cameraCharacteristics.get(
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL
        );
        Integer sensorOrientation = cameraCharacteristics.get(
                CameraCharacteristics.SENSOR_ORIENTATION
        );
        Range<Integer>[] fpsRanges = cameraCharacteristics.get(
                CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES
        );
        int[] aeModes = cameraCharacteristics.get(
                CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES
        );
        Boolean flashAvailable = cameraCharacteristics.get(
                CameraCharacteristics.FLASH_INFO_AVAILABLE
        );
        Rect activeArray = cameraCharacteristics.get(
                CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE
        );
        diagnostics.log("camera capabilities: id=" + id
                + ", facing=" + facing
                + ", hardwareLevel=" + hardwareLevelName(hardwareLevel)
                + ", sensorOrientation=" + sensorOrientation
                + ", activeArray=" + activeArray
                + ", flashAvailable=" + flashAvailable
                + ", aeModes=" + Arrays.toString(aeModes)
                + ", fpsRanges=" + Arrays.toString(fpsRanges)
                + ", outputSizes=" + Arrays.toString(sizes));
    }

    @NonNull
    private static String hardwareLevelName(@Nullable Integer level) {
        if (level == null) return "unknown";
        if (level == CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY) return "LEGACY";
        if (level == CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED) return "LIMITED";
        if (level == CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL) return "FULL";
        if (level == CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3) return "LEVEL_3";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                && level == CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL) {
            return "EXTERNAL";
        }
        return String.valueOf(level);
    }

    @NonNull
    private static String cameraErrorName(int error) {
        switch (error) {
            case CameraDevice.StateCallback.ERROR_CAMERA_IN_USE:
                return "CAMERA_IN_USE";
            case CameraDevice.StateCallback.ERROR_MAX_CAMERAS_IN_USE:
                return "MAX_CAMERAS_IN_USE";
            case CameraDevice.StateCallback.ERROR_CAMERA_DISABLED:
                return "CAMERA_DISABLED";
            case CameraDevice.StateCallback.ERROR_CAMERA_DEVICE:
                return "CAMERA_DEVICE";
            case CameraDevice.StateCallback.ERROR_CAMERA_SERVICE:
                return "CAMERA_SERVICE";
            default:
                return "UNKNOWN";
        }
    }

    private static long elapsedMs(long startedNs) {
        return startedNs == 0
                ? -1
                : (SystemClock.elapsedRealtimeNanos() - startedNs) / 1_000_000L;
    }

    private static float readSensorAspectRatio(@Nullable CameraCharacteristics characteristics) {
        if (characteristics == null) return 0f;
        Rect active = characteristics.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
        if (active == null || active.width() <= 0 || active.height() <= 0) return 0f;
        int w = active.width();
        int h = active.height();
        return Math.max(w, h) / (float) Math.min(w, h);
    }

    private static float landscapeAspect(@NonNull Size size) {
        int shortSide = Math.min(size.getWidth(), size.getHeight());
        int longSide = Math.max(size.getWidth(), size.getHeight());
        return shortSide <= 0 ? 1f : (longSide / (float) shortSide);
    }

    @NonNull
    private static OutputPair chooseOutputPair(
            @NonNull Size[] sizes,
            @NonNull RoundVideoSession.OutputResolution outputResolution,
            @NonNull RoundVideoSession.CameraResolution requestedResolution
    ) {
        return chooseOutputPair(sizes, outputResolution, requestedResolution, 0f);
    }

    @NonNull
    private static OutputPair chooseOutputPair(
            @NonNull Size[] sizes,
            @NonNull RoundVideoSession.OutputResolution outputResolution,
            @NonNull RoundVideoSession.CameraResolution requestedResolution,
            float sensorAspectRatio
    ) {
        int preferredCrop = getSourceCropSize(outputResolution, requestedResolution);
        OutputPair preferred = chooseTierPair(
                sizes,
                preferredCrop,
                requestedResolution,
                sensorAspectRatio
        );
        if (preferred != null) return preferred;

        if (outputResolution == RoundVideoSession.OutputResolution.P360
                && requestedResolution == RoundVideoSession.CameraResolution.MEDIUM) {
            OutputPair mediumFallback = chooseTierPair(
                    sizes,
                    480,
                    RoundVideoSession.CameraResolution.MEDIUM,
                    sensorAspectRatio
            );
            if (mediumFallback != null) return mediumFallback;
        }

        int lowCrop = outputResolution.getSize();
        if (requestedResolution != RoundVideoSession.CameraResolution.LOW) {
            OutputPair low = chooseTierPair(
                    sizes,
                    lowCrop,
                    RoundVideoSession.CameraResolution.LOW,
                    sensorAspectRatio
            );
            if (low != null) return low;
        }

        Size recording = chooseFallbackRecordingSize(sizes, outputResolution.getSize(), sensorAspectRatio);
        int cropSize = Math.min(shortSide(recording), MAXIMUM_SOURCE_SHORT_SIDE);
        return new OutputPair(
                choosePreviewSize(sizes, recording),
                recording,
                RoundVideoSession.CameraResolution.LOW,
                cropSize
        );
    }

    @Nullable
    private static OutputPair chooseTierPair(
            @NonNull Size[] sizes,
            int cropSize,
            @NonNull RoundVideoSession.CameraResolution resolution,
            float sensorAspectRatio
    ) {
        OutputPair best = null;
        for (Size recording : sizes) {
            if (!isValidTierSize(recording, cropSize)) continue;
            Size preview = choosePreviewSize(sizes, recording);
            int effectiveCrop = Math.min(shortSide(recording), MAXIMUM_SOURCE_SHORT_SIDE);
            OutputPair candidate = new OutputPair(preview, recording, resolution, effectiveCrop);
            if (best == null || compareOutputPairs(candidate, best, sensorAspectRatio) < 0) best = candidate;
        }
        return best;
    }

    @NonNull
    private static Size chooseFallbackRecordingSize(@NonNull Size[] sizes, int outputSize, float sensorAspectRatio) {
        Size best = null;
        for (Size size : sizes) {
            if (!isWithinAbsoluteLimit(size) || shortSide(size) < outputSize) continue;
            if (best == null || compareRecordingFallback(size, best, sensorAspectRatio) < 0) best = size;
        }
        if (best != null) return best;
        for (Size size : sizes) {
            if (!isWithinAbsoluteLimit(size)) continue;
            if (best == null
                    || shortSide(size) > shortSide(best)
                    || shortSide(size) == shortSide(best) && area(size) < area(best)) {
                best = size;
            }
        }
        if (best != null) return best;
        throw new IllegalStateException("Camera has no output at or below the bandwidth cap");
    }

    private static int compareRecordingFallback(@NonNull Size left, @NonNull Size right, float sensorAspectRatio) {
        if (sensorAspectRatio > 0f) {
            boolean leftMatch = Math.abs(landscapeAspect(left) - sensorAspectRatio) <= 0.08f;
            boolean rightMatch = Math.abs(landscapeAspect(right) - sensorAspectRatio) <= 0.08f;
            if (leftMatch != rightMatch) return leftMatch ? -1 : 1;
        }
        return Long.compare(area(left), area(right));
    }

    private static int getSourceCropSize(
            @NonNull RoundVideoSession.OutputResolution outputResolution,
            @NonNull RoundVideoSession.CameraResolution cameraResolution
    ) {
        int outputSize = outputResolution.getSize();
        if (cameraResolution == RoundVideoSession.CameraResolution.LOW) {
            return outputSize;
        }
        if (outputSize > 480) {
            return cameraResolution == RoundVideoSession.CameraResolution.HIGH
                    ? Math.min(MAXIMUM_SOURCE_SHORT_SIDE, outputSize * 2)
                    : Math.min(MAXIMUM_SOURCE_SHORT_SIDE, outputSize * 3 / 2);
        }
        if (outputResolution == RoundVideoSession.OutputResolution.P480) {
            return cameraResolution == RoundVideoSession.CameraResolution.HIGH ? 960 : 720;
        }
        return cameraResolution == RoundVideoSession.CameraResolution.HIGH ? 720 : 540;
    }

    @NonNull
    private static Size choosePreviewSize(@NonNull Size[] sizes, @NonNull Size recording) {
        Size best = recording;
        for (Size size : sizes) {
            if (hasSameAspectRatio(size, recording) && comparePreviewSizes(size, best) < 0) best = size;
        }
        return best;
    }

    private static int comparePreviewSizes(Size left, Size right) {
        int leftError = Math.abs(shortSide(left) - PREVIEW_SHORT_SIDE);
        int rightError = Math.abs(shortSide(right) - PREVIEW_SHORT_SIDE);
        return leftError != rightError
                ? Integer.compare(leftError, rightError)
                : Long.compare(area(left), area(right));
    }

    private static int compareOutputPairs(OutputPair left, OutputPair right, float sensorAspectRatio) {
        if (sensorAspectRatio > 0f) {
            boolean leftMatch = Math.abs(landscapeAspect(left.recording) - sensorAspectRatio) <= 0.08f;
            boolean rightMatch = Math.abs(landscapeAspect(right.recording) - sensorAspectRatio) <= 0.08f;
            if (leftMatch != rightMatch) return leftMatch ? -1 : 1;
        }
        int leftError = Math.abs(shortSide(left.preview) - PREVIEW_SHORT_SIDE);
        int rightError = Math.abs(shortSide(right.preview) - PREVIEW_SHORT_SIDE);
        if (leftError != rightError) return Integer.compare(leftError, rightError);
        long leftArea = area(left.preview) + area(left.recording);
        long rightArea = area(right.preview) + area(right.recording);
        return leftArea != rightArea
                ? Long.compare(leftArea, rightArea)
                : Long.compare(area(left.recording), area(right.recording));
    }

    private static boolean hasSameAspectRatio(Size left, Size right) {
        return (long) left.getWidth() * right.getHeight()
                == (long) left.getHeight() * right.getWidth();
    }

    private static boolean isValidTierSize(@NonNull Size size, int cropSize) {
        int maximumShortSide = cropSize
                + cropSize * MAXIMUM_CROP_OVERSIZE_PERCENT / 100;
        int maximumLongSide = Math.min(MAXIMUM_SOURCE_LONG_SIDE, cropSize * 2);
        int shortSide = shortSide(size);
        int longSide = Math.max(size.getWidth(), size.getHeight());
        return shortSide >= cropSize
                && shortSide <= maximumShortSide
                && longSide <= maximumLongSide;
    }

    private static boolean isWithinAbsoluteLimit(@NonNull Size size) {
        return shortSide(size) <= MAXIMUM_SOURCE_SHORT_SIDE
                && Math.max(size.getWidth(), size.getHeight()) <= MAXIMUM_SOURCE_LONG_SIDE;
    }

    private static int shortSide(Size size) {
        return Math.min(size.getWidth(), size.getHeight());
    }

    private static long area(Size size) {
        return (long) size.getWidth() * size.getHeight();
    }

    private static boolean contains(@Nullable int[] values, int target) {
        if (values == null) return false;
        for (int value : values) if (value == target) return true;
        return false;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static final class FrameRatePlan {
        final RoundVideoSession.FrameRate frameRate;
        final Range<Integer> fpsRange;
        final OutputPair outputPair;
        final boolean highSpeed;
        final int frameDivisor;

        FrameRatePlan(
                @NonNull RoundVideoSession.FrameRate frameRate,
                @Nullable Range<Integer> fpsRange,
                @NonNull OutputPair outputPair
        ) {
            this(frameRate, fpsRange, outputPair, false, 1);
        }

        FrameRatePlan(
                @NonNull RoundVideoSession.FrameRate frameRate,
                @Nullable Range<Integer> fpsRange,
                @NonNull OutputPair outputPair,
                boolean highSpeed,
                int frameDivisor
        ) {
            this.frameRate = frameRate;
            this.fpsRange = fpsRange;
            this.outputPair = outputPair;
            this.highSpeed = highSpeed;
            this.frameDivisor = Math.max(1, frameDivisor);
        }
    }

    private static final class CameraCandidate {
        final String id;
        final CameraCharacteristics characteristics;
        final Size[] sizes;
        final OutputPair regularPair;
        final FrameRatePlan frameRatePlan;

        CameraCandidate(
                @NonNull String id,
                @NonNull CameraCharacteristics characteristics,
                @NonNull Size[] sizes,
                @NonNull OutputPair regularPair,
                @NonNull FrameRatePlan frameRatePlan
        ) {
            this.id = id;
            this.characteristics = characteristics;
            this.sizes = sizes;
            this.regularPair = regularPair;
            this.frameRatePlan = frameRatePlan;
        }
    }

    private static final class OutputPair {
        final Size preview;
        final Size recording;
        final RoundVideoSession.CameraResolution cameraResolution;
        final int cropSize;

        OutputPair(
                Size preview,
                Size recording,
                RoundVideoSession.CameraResolution cameraResolution,
                int cropSize
        ) {
            this.preview = preview;
            this.recording = recording;
            this.cameraResolution = cameraResolution;
            this.cropSize = cropSize;
        }
    }
}
