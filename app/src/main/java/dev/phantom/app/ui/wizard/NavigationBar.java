package dev.phantom.app.ui.wizard;

import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.widget.Button;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;

import dev.phantom.app.R;

public class NavigationBar extends LinearLayout {
    public interface NavigationBarListener {
        void onNavigateBack();
        void onNavigateNext();
    }

    private Button mBackButton;
    private Button mNextButton;
    private NavigationBarListener mListener;

    public NavigationBar(Context context) {
        this(context, null);
    }

    public NavigationBar(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public NavigationBar(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setOrientation(HORIZONTAL);
        LayoutInflater.from(context).inflate(R.layout.phantom_wizard_nav_bar, this, true);
        mBackButton = findViewById(R.id.wizard_nav_back);
        mNextButton = findViewById(R.id.wizard_nav_next);
        mBackButton.setOnClickListener(v -> {
            if (mListener != null) mListener.onNavigateBack();
        });
        mNextButton.setOnClickListener(v -> {
            if (mListener != null) mListener.onNavigateNext();
        });
    }

    public void setNavigationBarListener(NavigationBarListener listener) {
        mListener = listener;
    }

    public Button getBackButton() {
        return mBackButton;
    }

    public Button getNextButton() {
        return mNextButton;
    }
}
