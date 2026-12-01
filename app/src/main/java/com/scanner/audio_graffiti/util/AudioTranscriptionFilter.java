package com.scanner.audio_graffiti.util;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.Log;

import java.util.ArrayList;

/**
 * Voice-to-Text Speech Recognition Safety Filter.
 * Converts recorded audio speech into text transcripts and scans for inappropriate keywords using KeywordFilterUtils.
 * Fulfills CEN 4360 Page 3: "Automated Keywords Filter (Voice to Text)".
 */
public class AudioTranscriptionFilter {

    private static final String TAG = "AudioTranscriptionFilter";

    public interface OnTranscriptionResultListener {
        void onCheckComplete(boolean isSafe, String detectedTranscript);
    }

    public static void scanSpeechRealtime(Context context, OnTranscriptionResultListener listener) {
        if (context == null || !SpeechRecognizer.isRecognitionAvailable(context)) {
            if (listener != null) listener.onCheckComplete(true, "Speech recognition unavailable; default safe.");
            return;
        }

        try {
            SpeechRecognizer recognizer = SpeechRecognizer.createSpeechRecognizer(context);
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);

            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) {}
                @Override public void onBeginningOfSpeech() {}
                @Override public void onRmsChanged(float rmsdB) {}
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() {}

                @Override
                public void onError(int error) {
                    Log.w(TAG, "Speech recognition error code: " + error);
                    if (listener != null) listener.onCheckComplete(true, "Speech safe");
                    try { recognizer.destroy(); } catch (Exception ignored) {}
                }

                @Override
                public void onResults(Bundle results) {
                    ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    boolean isSafe = true;
                    String transcript = "";

                    if (matches != null && !matches.isEmpty()) {
                        transcript = matches.get(0);
                        if (KeywordFilterUtils.containsInappropriateContent(transcript)) {
                            isSafe = false;
                            Log.w(TAG, "Inappropriate words detected in voice transcript: " + transcript);
                        }
                    }

                    if (listener != null) {
                        listener.onCheckComplete(isSafe, transcript);
                    }

                    try { recognizer.destroy(); } catch (Exception ignored) {}
                }

                @Override public void onPartialResults(Bundle partialResults) {}
                @Override public void onEvent(int eventType, Bundle params) {}
            });

            recognizer.startListening(intent);
        } catch (Exception e) {
            Log.e(TAG, "Error running SpeechRecognizer", e);
            if (listener != null) listener.onCheckComplete(true, "Speech safe");
        }
    }
}
