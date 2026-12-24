package com.limelight.ui.keys;

import android.annotation.TargetApi;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.CompletionInfo;
import android.view.inputmethod.CorrectionInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.SurroundingText;
import android.view.inputmethod.TextAttribute;
import android.view.inputmethod.TextSnapshot;
import android.widget.EditText;

import com.limelight.binding.clipboard.AndroidClipboard;
import com.limelight.binding.input.KeyboardTranslator;
import com.limelight.nvstream.input.KeyboardPacket;

public class LiveTypingEditText extends EditText {
    private static final int IME_FLAGS = EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN
            | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;

    private KeySender sender;
    private KeyboardTranslator translator;
    private boolean live = true;
    private boolean raw;
    private static CharSequence draft = "";
    private Runnable bufferAction;
    private LiveConnection connection;

    public LiveTypingEditText(Context context) {
        super(context);
        setSingleLine(true);
        setImeOptions(EditorInfo.IME_ACTION_SEND | IME_FLAGS);
        setInputType(liveInputType());
    }

    public void setSender(KeySender sender) {
        this.sender = sender;
    }

    public void setBufferAction(Runnable action) {
        this.bufferAction = action;
    }

    public boolean isLive() {
        return live;
    }

    public boolean isRaw() {
        return raw;
    }

    public void setRaw(boolean raw) {
        this.raw = raw;
        if (live) {
            setInputType(liveInputType());
            restart();
        }
    }

    public void setLive(boolean live) {
        if (this.live == live) {
            return;
        }
        if (live) {
            keepDraft();
        }
        this.live = live;
        if (connection != null) {
            connection.dead = true;
            connection = null;
        }
        if (live) {
            setText("");
            setSingleLine(true);
            setInputType(liveInputType());
        } else {
            setSingleLine(false);
            setMaxLines(3);
            setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            setText(draft);
            setSelection(getText().length());
        }
        setImeOptions(EditorInfo.IME_ACTION_SEND | IME_FLAGS);
        restart();
    }

    void keepDraft() {
        if (!live) {
            draft = getText().toString();
        }
    }

    private int liveInputType() {
        if (raw) {
            return InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        }
        return InputType.TYPE_CLASS_TEXT;
    }

    private void restart() {
        if (isFocused()) {
            InputMethodManager imm = inputMethodManager();
            if (imm != null) {
                imm.restartInput(this);
            }
        }
    }

    private InputMethodManager inputMethodManager() {
        return (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
    }

    public void forgetSentText() {
        if (live && connection != null && !connection.mirror.isEmpty()) {
            connection.dead = true;
            connection = null;
            restart();
        }
    }

    public boolean pasteFromClipboard() {
        return pasteFromClipboard(false);
    }

    public boolean pasteFromClipboard(boolean asTyping) {
        if (sender == null) {
            return false;
        }
        ClipboardManager clipboard = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData clip = clipboard != null ? clipboard.getPrimaryClip() : null;
        if (clip == null || clip.getItemCount() == 0) {
            return false;
        }
        CharSequence text = clip.getItemAt(0).coerceToText(getContext());
        if (text == null || text.length() == 0) {
            return false;
        }
        if (live) {
            forgetSentText();
            if (asTyping || AndroidClipboard.isSensitive(clip.getDescription())) {
                sender.typeText(text);
            } else {
                sender.pasteClip(text);
            }
        } else {
            int start = Math.max(0, Math.min(getSelectionStart(), getSelectionEnd()));
            int end = Math.max(0, Math.max(getSelectionStart(), getSelectionEnd()));
            getText().replace(start, end, text.toString());
        }
        return true;
    }

    private static boolean isPaste(int id) {
        return id == android.R.id.paste || id == android.R.id.pasteAsPlainText;
    }

    @Override
    public boolean onTextContextMenuItem(int id) {
        if (live && isPaste(id)) {
            pasteFromClipboard();
            return true;
        }
        return super.onTextContextMenuItem(id);
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        if (live) {
            outAttrs.inputType = liveInputType();
            outAttrs.imeOptions = EditorInfo.IME_ACTION_SEND | IME_FLAGS;
            outAttrs.initialSelStart = 0;
            outAttrs.initialSelEnd = 0;
            connection = new LiveConnection(this);
            return connection;
        }
        InputConnection ic = super.onCreateInputConnection(outAttrs);
        outAttrs.imeOptions = (outAttrs.imeOptions & ~EditorInfo.IME_MASK_ACTION) | EditorInfo.IME_ACTION_SEND | IME_FLAGS;
        outAttrs.imeOptions &= ~EditorInfo.IME_FLAG_NO_ENTER_ACTION;
        return ic;
    }

    @Override
    public void onEditorAction(int actionCode) {
        if (!live && bufferAction != null) {
            bufferAction.run();
            return;
        }
        super.onEditorAction(actionCode);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (live) {
            forgetSentText();
            return false;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (live) {
            return false;
        }
        return super.onKeyUp(keyCode, event);
    }

    private final class LiveConnection extends BaseInputConnection implements TextMirror.Sink {
        final TextMirror mirror = new TextMirror(this);
        boolean dead;
        private int batchDepth;

        LiveConnection(LiveTypingEditText target) {
            super(target, false);
        }

        @Override
        public void erase(int count, boolean pureDelete) {
            if (sender != null) {
                sender.erase(count, pureDelete);
            }
        }

        @Override
        public void type(String text) {
            if (sender != null) {
                sender.paste(text);
            }
        }

        @Override
        public void forwardDelete(int count) {
            if (sender != null) {
                for (int i = 0; i < count; i++) {
                    sender.tap(KeyCodes.DELETE, 0);
                }
            }
        }

        private boolean edit(Runnable change) {
            if (dead) {
                return true;
            }
            boolean shortcut = sender != null && sender.shortcutActive();
            change.run();
            if (shortcut) {
                forgetSentText();
            }
            report();
            return true;
        }

        private void report() {
            if (dead || batchDepth > 0) {
                return;
            }
            InputMethodManager imm = inputMethodManager();
            if (imm != null) {
                imm.updateSelection(LiveTypingEditText.this, mirror.length(), mirror.length(),
                        mirror.composingStart(), mirror.composingEnd());
            }
        }

        @Override
        public boolean beginBatchEdit() {
            batchDepth++;
            return true;
        }

        @Override
        public boolean endBatchEdit() {
            if (batchDepth > 0) {
                batchDepth--;
                report();
            }
            return batchDepth > 0;
        }

        @Override
        public boolean commitText(final CharSequence text, int newCursorPosition) {
            return edit(new Runnable() {
                @Override
                public void run() {
                    mirror.commit(text == null ? "" : KeySender.normalizeNewlines(text));
                }
            });
        }

        @Override
        public boolean setComposingText(final CharSequence text, int newCursorPosition) {
            return edit(new Runnable() {
                @Override
                public void run() {
                    mirror.setComposingText(text == null ? "" : KeySender.normalizeNewlines(text));
                }
            });
        }

        @TargetApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        @Override
        public boolean replaceText(final int start, final int end, final CharSequence text,
                                   int newCursorPosition, TextAttribute textAttribute) {
            return edit(new Runnable() {
                @Override
                public void run() {
                    mirror.replace(start, end, KeySender.normalizeNewlines(text));
                }
            });
        }

        @Override
        public boolean setComposingRegion(int start, int end) {
            if (!dead) {
                mirror.setComposingRegion(start, end);
                report();
            }
            return true;
        }

        @Override
        public boolean finishComposingText() {
            if (!dead) {
                mirror.finishComposing();
                report();
            }
            return true;
        }

        @Override
        public boolean deleteSurroundingText(final int beforeLength, final int afterLength) {
            return edit(new Runnable() {
                @Override
                public void run() {
                    mirror.deleteSurrounding(beforeLength, afterLength);
                }
            });
        }

        @Override
        public boolean deleteSurroundingTextInCodePoints(final int beforeLength, final int afterLength) {
            return edit(new Runnable() {
                @Override
                public void run() {
                    mirror.deleteSurroundingCodePoints(beforeLength, afterLength);
                }
            });
        }

        @Override
        public boolean sendKeyEvent(final KeyEvent event) {
            if (event.getAction() != KeyEvent.ACTION_DOWN || sender == null
                    || KeyEvent.isModifierKey(event.getKeyCode())) {
                return true;
            }
            return edit(new Runnable() {
                @Override
                public void run() {
                    keyPressed(event);
                }
            });
        }

        private void keyPressed(KeyEvent event) {
            int mods = 0;
            if (event.isCtrlPressed()) {
                mods |= KeyboardPacket.MODIFIER_CTRL;
            }
            if (event.isShiftPressed()) {
                mods |= KeyboardPacket.MODIFIER_SHIFT;
            }
            if (event.isAltPressed()) {
                mods |= KeyboardPacket.MODIFIER_ALT;
            }
            if (event.isMetaPressed()) {
                mods |= KeyboardPacket.MODIFIER_META;
            }
            int unicode = event.getUnicodeChar();
            if (unicode > ' ' && (mods & ~KeyboardPacket.MODIFIER_SHIFT) == 0) {
                sender.typeChar(unicode);
                mirror.append(new String(Character.toChars(unicode)));
                return;
            }
            if (translator == null) {
                translator = new KeyboardTranslator();
            }
            int vk = translator.translate(event.getKeyCode(), -1) & 0xFF;
            if (vk == 0) {
                if (unicode > 0) {
                    sender.typeChar(unicode);
                    mirror.reset();
                }
                return;
            }
            sender.tap(vk, mods);
            if (mods == 0 && vk == KeyCodes.BACKSPACE) {
                mirror.removeLast();
            } else if (mods == 0 && vk == KeyCodes.SPACE) {
                mirror.append(" ");
            } else {
                mirror.reset();
            }
        }

        @Override
        public boolean performEditorAction(int editorAction) {
            if (dead) {
                return true;
            }
            if (sender != null) {
                sender.tap(KeyCodes.ENTER, 0);
            }
            mirror.reset();
            report();
            return true;
        }

        @Override
        public boolean performContextMenuAction(int id) {
            if (dead || !isPaste(id)) {
                return false;
            }
            pasteFromClipboard();
            return true;
        }

        @Override
        public CharSequence getTextBeforeCursor(int n, int flags) {
            String text = mirror.text();
            return text.substring(Math.max(0, text.length() - Math.max(0, n)));
        }

        @Override
        public CharSequence getTextAfterCursor(int n, int flags) {
            return "";
        }

        @Override
        public CharSequence getSelectedText(int flags) {
            return null;
        }

        @TargetApi(Build.VERSION_CODES.S)
        @Override
        public SurroundingText getSurroundingText(int beforeLength, int afterLength, int flags) {
            CharSequence before = getTextBeforeCursor(beforeLength, flags);
            return new SurroundingText(before, before.length(), before.length(), mirror.length() - before.length());
        }

        @TargetApi(Build.VERSION_CODES.TIRAMISU)
        @Override
        public TextSnapshot takeSnapshot() {
            return null;
        }

        @Override
        public int getCursorCapsMode(int reqModes) {
            return TextUtils.getCapsMode(mirror.text(), mirror.length(), reqModes);
        }

        @Override
        public ExtractedText getExtractedText(ExtractedTextRequest request, int flags) {
            ExtractedText extracted = new ExtractedText();
            extracted.text = mirror.text();
            extracted.partialStartOffset = -1;
            extracted.partialEndOffset = -1;
            extracted.selectionStart = mirror.length();
            extracted.selectionEnd = mirror.length();
            return extracted;
        }

        @Override
        public boolean setSelection(int start, int end) {
            report();
            return true;
        }

        @Override
        public boolean commitCompletion(CompletionInfo text) {
            return true;
        }

        @Override
        public boolean commitCorrection(CorrectionInfo correctionInfo) {
            return true;
        }

        @Override
        public boolean performPrivateCommand(String action, Bundle data) {
            return true;
        }
    }
}
