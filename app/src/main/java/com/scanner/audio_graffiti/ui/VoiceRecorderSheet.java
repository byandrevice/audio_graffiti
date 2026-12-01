package com.scanner.audio_graffiti.ui;

import android.content.Context;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.scanner.audio_graffiti.R;
import java.io.File;
import java.io.IOException;
import java.util.Locale;

/** Live recording sheet with levels, waveform, stop button, playback review, 60s max length cap, and POST VOICE DROP button. */
public final class VoiceRecorderSheet extends BottomSheetDialog {

    public interface OnVoiceDropPostedListener {
        boolean onVoiceDropPosted(File audioFile, long durationSeconds);
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final TextView title;
    private final TextView clock;
    private final TextView message;
    private final View stopButton;
    private final View cancelButton;
    private final View reviewContainer;
    private final MaterialButton playButton;
    private final MaterialButton sendButton;
    private final RecordingWaveformView waveform;

    private MediaRecorder recorder;
    private MediaPlayer player;
    private File output;
    private long started;
    private boolean recording;
    private long durationSeconds;
    private boolean posted;
    private boolean publishing;
    private boolean keepDraft;
    private boolean interruptedByLifecycle;
    private OnVoiceDropPostedListener postListener;

    public VoiceRecorderSheet(Context context) {
        this(context, null, null);
    }

    public VoiceRecorderSheet(Context context, String replyToUsername) {
        this(context, replyToUsername, null);
    }

    public VoiceRecorderSheet(Context context, String replyToUsername, OnVoiceDropPostedListener postListener) {
        super(context);
        setContentView(R.layout.campus_recorder_sheet);
        this.postListener = postListener;

        title = findViewById(R.id.recorder_title);
        clock = findViewById(R.id.recorder_clock);
        message = findViewById(R.id.recorder_message);
        stopButton = findViewById(R.id.recorder_stop);
        cancelButton = findViewById(R.id.btn_cancel_recording);
        reviewContainer = findViewById(R.id.playback_review_container);
        playButton = findViewById(R.id.recorder_play);
        sendButton = findViewById(R.id.btn_send_recording);
        waveform = findViewById(R.id.recorder_waveform);

        if (replyToUsername != null && !replyToUsername.isEmpty()) {
            if (title != null) title.setText("RECORDING REPLY TO " + replyToUsername.toUpperCase());
        }

        if (stopButton != null) {
            stopButton.setOnClickListener(view -> {
                if (recording) stopCapture();
                else dismiss();
            });
        }

        if (cancelButton != null) {
            cancelButton.setOnClickListener(view -> {
                stopCapture();
                dismiss();
            });
        }

        if (playButton != null) {
            playButton.setOnClickListener(view -> togglePlayback());
        }

        // "POST VOICE DROP" Button Click Listener -> Triggers map pin placement
        if (sendButton != null) {
            sendButton.setOnClickListener(view -> {
                if (recording || publishing || output == null || !output.isFile()) return;
                if (VoiceRecorderSheet.this.postListener != null) {
                    if (!VoiceRecorderSheet.this.postListener.onVoiceDropPosted(output, durationSeconds)) return;
                    posted = true;
                }
                Toast.makeText(getContext(), "🎧 Voice drop posted on UCF Campus!", Toast.LENGTH_SHORT).show();
                dismiss();
            });
        }

        setCanceledOnTouchOutside(false);
        setOnShowListener(dialog -> getBehavior().setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED));
        setOnDismissListener(dialog -> {
            stopCapture();
            releasePlayer();
            if (!posted && !keepDraft && !publishing && output != null) output.delete();
        });
    }

    /** Keep the reviewed file available until the cloud write is acknowledged. */
    public void showPublishingState(boolean busy, String error) {
        publishing = busy;
        setCancelable(!busy);
        if (cancelButton != null) cancelButton.setEnabled(!busy);
        if (sendButton != null) {
            sendButton.setEnabled(!busy);
            sendButton.setText(busy ? "POSTING…" : "POST VOICE DROP");
        }
        if (message != null) message.setText(busy ? "Publishing your recording…"
                : error != null ? error : "Your recording is ready to post.");
    }

    public void completePublishing() {
        publishing = false;
        posted = true;
        if (output != null) output.delete(); // The shared copy is now confirmed.
        dismiss();
    }

    public void setOnVoiceDropPostedListener(OnVoiceDropPostedListener listener) {
        this.postListener = listener;
    }

    @SuppressWarnings("deprecation")
    public void beginRecording() {
        try {
            File drafts = new File(getContext().getFilesDir(), "voice-drafts");
            if (!drafts.exists() && !drafts.mkdirs()) throw new IOException("Cannot create drafts directory");
            output = File.createTempFile("voice-drop-", ".m4a", drafts);
            recorder = new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setMaxDuration(60_000);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioEncodingBitRate(64000);
            recorder.setAudioChannels(1);
            recorder.setAudioSamplingRate(44100);
            recorder.setOutputFile(output.getAbsolutePath());
            recorder.setOnErrorListener((source, what, extra) -> recordingFailed(R.string.campus_recording_error));
            recorder.setOnInfoListener((source, what, extra) -> {
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) stopCapture();
            });
            recorder.prepare();
            recorder.start();
            started = SystemClock.elapsedRealtime();
            recording = true;
            handler.post(tick);
        } catch (IOException | RuntimeException error) {
            recordingFailed(R.string.campus_recording_error);
        }
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!recording || recorder == null) return;
            long seconds = (SystemClock.elapsedRealtime() - started) / 1000;
            if (clock != null) {
                clock.setText(String.format(Locale.getDefault(), "%02d:%02d / 01:00", seconds / 60, seconds % 60));
            }

            // 60-Second Maximum Recording Cap
            if (seconds >= 60) {
                Toast.makeText(getContext(), "⏱️ Reached 60s maximum recording length cap!", Toast.LENGTH_LONG).show();
                stopCapture();
                return;
            }

            if (waveform != null) {
                try {
                    waveform.addAmplitude((float) Math.sqrt(recorder.getMaxAmplitude() / 32767f));
                } catch (RuntimeException error) {
                    recordingFailed(R.string.campus_recording_error);
                    return;
                }
            }
            handler.postDelayed(this, 80);
        }
    };

    public void stopCapture() {
        if (!recording) return;
        durationSeconds = Math.min(60, Math.max(1, (SystemClock.elapsedRealtime() - started) / 1000));
        recording = false;
        handler.removeCallbacks(tick);
        try {
            recorder.stop();
        } catch (RuntimeException error) {
            recordingFailed(R.string.campus_recording_short);
            return;
        } finally {
            releaseRecorder();
        }

        showReview("Voice drop saved and ready to post!");
    }

    private void showReview(String reviewMessage) {
        if (title != null) title.setText("RECORDED");
        if (clock != null) clock.setText(String.format(Locale.getDefault(), "%02d:%02d / 01:00", durationSeconds / 60, durationSeconds % 60));
        if (stopButton != null) stopButton.setVisibility(View.GONE);
        if (message != null) {
            message.setText(reviewMessage);
        }
        if (reviewContainer != null) {
            reviewContainer.setVisibility(View.VISIBLE);
        }
    }

    /** Finish capture before recreation; only the private draft and review state survive. */
    public Bundle saveDraftState() {
        boolean interrupted = recording || interruptedByLifecycle;
        stopCapture();
        pausePlayback();
        if (output == null || !output.isFile() || output.length() == 0) return null;
        Bundle state = new Bundle();
        state.putString("file", output.getAbsolutePath());
        state.putLong("duration", durationSeconds);
        state.putBoolean("interrupted", interrupted);
        return state;
    }

    public boolean restoreDraftState(Bundle state) {
        String path = state.getString("file");
        if (path == null) return false;
        File draft = new File(path);
        if (!draft.isFile() || draft.length() == 0) return false;
        output = draft;
        durationSeconds = state.getLong("duration", 1);
        showReview(state.getBoolean("interrupted")
                ? "Recording stopped when the screen changed. Your draft is ready to review."
                : "Your recording is ready to review.");
        return true;
    }

    public void dismissForRecreation() {
        keepDraft = true;
        dismiss();
    }

    public void stopForLifecycle() {
        if (recording) interruptedByLifecycle = true;
        stopCapture();
        pausePlayback();
    }

    private void recordingFailed(int messageId) {
        recording = false;
        handler.removeCallbacks(tick);
        releaseRecorder();
        if (output != null) {
            output.delete();
            output = null;
        }
        if (title != null) title.setText(R.string.campus_recording_error);
        if (stopButton != null) stopButton.setVisibility(View.GONE);
        Toast.makeText(getContext(), messageId, Toast.LENGTH_LONG).show();
        if (message != null) {
            message.setText(messageId);
        }
        if (reviewContainer != null) {
            reviewContainer.setVisibility(View.GONE);
        }
    }

    private void releaseRecorder() {
        if (recorder != null) {
            recorder.release();
            recorder = null;
        }
    }

    private void releasePlayer() {
        if (player != null) {
            player.release();
            player = null;
        }
        if (playButton != null) playButton.setText("Play recording");
    }

    public void pausePlayback() {
        if (player != null && player.isPlaying()) {
            player.pause();
            if (playButton != null) playButton.setText("Play recording");
        }
    }

    private void togglePlayback() {
        try {
            if (player != null && player.isPlaying()) {
                pausePlayback();
                return;
            }
            if (player == null && output != null) {
                player = new MediaPlayer();
                player.setDataSource(output.getAbsolutePath());
                player.prepare();
                player.setOnCompletionListener(media -> releasePlayer());
                player.setOnErrorListener((media, what, extra) -> {
                    releasePlayer();
                    return true;
                });
            }
            if (player != null) {
                player.start();
                if (playButton != null) playButton.setText("Pause");
            }
        } catch (IOException | RuntimeException error) {
            releasePlayer();
            if (message != null) {
                message.setText(R.string.campus_recording_error);
            }
        }
    }
}
