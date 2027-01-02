package org.hirotests.galaxy270;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

public final class Field extends Activity {
    EditText editor;
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        editor = new EditText(this);
        editor.setInputType(InputType.TYPE_CLASS_TEXT);
        editor.setSingleLine(true);
        editor.setSaveEnabled(false);
        editor.setImportantForAutofill(EditText.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        editor.setImportantForContentCapture(EditText.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        editor.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_ACTION_NONE);
        setContentView(editor);
        editor.requestFocus();
    }
    void resetInput() {
        editor.setText("");
        editor.requestFocus();
        InputMethodManager ime = getSystemService(InputMethodManager.class);
        ime.restartInput(editor);
        ime.showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT);
    }
}
