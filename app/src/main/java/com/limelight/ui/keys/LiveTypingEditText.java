package com.limelight.ui.keys;

import android.content.Context;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

public class LiveTypingEditText extends EditText {
    private static final int IME_FLAGS = EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN;

    private KeySender sender;
    private boolean live = true;
    private Runnable bufferAction;

    public LiveTypingEditText(Context context) {
        super(context);
        setSingleLine(true);
        setImeOptions(EditorInfo.IME_ACTION_SEND | IME_FLAGS);
        setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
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

    public void setLive(boolean live) {
        this.live = live;
        if (live) {
            setText("");
            setSingleLine(true);
            setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        } else {
            setSingleLine(false);
            setMaxLines(3);
            setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        }
        setImeOptions(EditorInfo.IME_ACTION_SEND | IME_FLAGS);
        if (isFocused()) {
            InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.restartInput(this);
            }
        }
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        if (live) {
            outAttrs.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
            outAttrs.imeOptions = EditorInfo.IME_ACTION_SEND | IME_FLAGS;
            outAttrs.initialSelStart = 0;
            outAttrs.initialSelEnd = 0;
            return new LiveConnection(this);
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

    private final class LiveConnection extends BaseInputConnection {
        private String composingSent = "";

        LiveConnection(LiveTypingEditText target) {
            super(target, false);
        }

        private void replaceComposing(String text) {
            if (sender == null) {
                composingSent = text;
                return;
            }
            int common = 0;
            int max = Math.min(composingSent.length(), text.length());
            while (common < max && composingSent.charAt(common) == text.charAt(common)) {
                common++;
            }
            int removed = composingSent.codePointCount(common, composingSent.length());
            if (removed > 0) {
                sender.backspace(removed);
            }
            if (common < text.length()) {
                sender.typeText(text.substring(common));
            }
            composingSent = text;
        }

        @Override
        public boolean commitText(CharSequence text, int newCursorPosition) {
            replaceComposing(text == null ? "" : text.toString());
            composingSent = "";
            return true;
        }

        @Override
        public boolean setComposingText(CharSequence text, int newCursorPosition) {
            replaceComposing(text == null ? "" : text.toString());
            return true;
        }

        @Override
        public boolean setComposingRegion(int start, int end) {
            return true;
        }

        @Override
        public boolean finishComposingText() {
            composingSent = "";
            return true;
        }

        @Override
        public boolean deleteSurroundingText(int beforeLength, int afterLength) {
            if (sender != null) {
                if (composingSent.length() > 0) {
                    int drop = Math.min(beforeLength, composingSent.length());
                    composingSent = composingSent.substring(0, composingSent.length() - drop);
                    sender.backspace(drop);
                    beforeLength -= drop;
                }
                sender.backspace(beforeLength);
                for (int i = 0; i < afterLength; i++) {
                    sender.tap(KeyCodes.DELETE, 0);
                }
            }
            return true;
        }

        @Override
        public boolean deleteSurroundingTextInCodePoints(int beforeLength, int afterLength) {
            return deleteSurroundingText(beforeLength, afterLength);
        }

        @Override
        public boolean sendKeyEvent(KeyEvent event) {
            if (event.getAction() != KeyEvent.ACTION_DOWN || sender == null) {
                return true;
            }
            composingSent = "";
            switch (event.getKeyCode()) {
                case KeyEvent.KEYCODE_DEL:
                    sender.tap(KeyCodes.BACKSPACE, 0);
                    return true;
                case KeyEvent.KEYCODE_FORWARD_DEL:
                    sender.tap(KeyCodes.DELETE, 0);
                    return true;
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_NUMPAD_ENTER:
                    sender.tap(KeyCodes.ENTER, 0);
                    return true;
                case KeyEvent.KEYCODE_TAB:
                    sender.tap(KeyCodes.TAB, 0);
                    return true;
                case KeyEvent.KEYCODE_SPACE:
                    sender.tap(KeyCodes.SPACE, 0);
                    return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    sender.tap(KeyCodes.LEFT, 0);
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    sender.tap(KeyCodes.RIGHT, 0);
                    return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                    sender.tap(KeyCodes.UP, 0);
                    return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    sender.tap(KeyCodes.DOWN, 0);
                    return true;
                default:
                    int unicode = event.getUnicodeChar();
                    if (unicode > 0) {
                        sender.typeChar(unicode);
                    }
                    return true;
            }
        }

        @Override
        public boolean performEditorAction(int editorAction) {
            composingSent = "";
            if (sender != null) {
                sender.tap(KeyCodes.ENTER, 0);
            }
            return true;
        }

        @Override
        public CharSequence getTextBeforeCursor(int n, int flags) {
            return "";
        }

        @Override
        public CharSequence getTextAfterCursor(int n, int flags) {
            return "";
        }

        @Override
        public CharSequence getSelectedText(int flags) {
            return null;
        }

        @Override
        public ExtractedText getExtractedText(ExtractedTextRequest request, int flags) {
            return null;
        }

        @Override
        public boolean setSelection(int start, int end) {
            return true;
        }

        @Override
        public boolean commitCompletion(android.view.inputmethod.CompletionInfo text) {
            return true;
        }

        @Override
        public boolean commitCorrection(android.view.inputmethod.CorrectionInfo correctionInfo) {
            return true;
        }
    }
}
