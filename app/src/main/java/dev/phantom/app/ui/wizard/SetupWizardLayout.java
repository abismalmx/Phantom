package dev.phantom.app.ui.wizard;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

import dev.phantom.app.R;

// Local replacement for com.android.setupwizardlib.SetupWizardLayout.
// Children declared in XML are hosted inside the content frame.
public class SetupWizardLayout extends LinearLayout {
    private TextView mHeader;
    private ProgressBar mProgress;
    private FrameLayout mContent;
    private NavigationBar mNavigationBar;
    private final View[] mSteps = new View[4];
    private List<View> mInternalChildren;

    public SetupWizardLayout(Context context) {
        this(context, null);
    }

    public SetupWizardLayout(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public SetupWizardLayout(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setOrientation(VERTICAL);
        LayoutInflater.from(context).inflate(R.layout.phantom_wizard_layout, this, true);
        mHeader = findViewById(R.id.wizard_header);
        mProgress = findViewById(R.id.wizard_progress);
        mContent = findViewById(R.id.wizard_content);
        mNavigationBar = findViewById(R.id.wizard_nav);
        mSteps[0] = findViewById(R.id.wizard_step_0);
        mSteps[1] = findViewById(R.id.wizard_step_1);
        mSteps[2] = findViewById(R.id.wizard_step_2);
        mSteps[3] = findViewById(R.id.wizard_step_3);
        mInternalChildren = new ArrayList<>();
        for (int i = 0; i < getChildCount(); i++) {
            mInternalChildren.add(getChildAt(i));
        }
    }

    // Highlights the current wizard step (0-based) in the dot indicator.
    public void setStep(int step) {
        for (int i = 0; i < mSteps.length; i++) {
            mSteps[i].setBackgroundResource(i == step
                    ? R.drawable.bg_wizard_dot_active
                    : R.drawable.bg_wizard_dot_idle);
        }
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        List<View> external = new ArrayList<>();
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (!mInternalChildren.contains(child)) {
                external.add(child);
            }
        }
        for (View child : external) {
            removeView(child);
            ViewGroup.LayoutParams params = child.getLayoutParams();
            mContent.addView(child, params != null ? params :
                    new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    public NavigationBar getNavigationBar() {
        return mNavigationBar;
    }

    public void setHeaderText(int resId) {
        mHeader.setText(resId);
    }

    public void setLayoutBackground(Drawable drawable) {
        setBackground(drawable);
    }

    public void setDecorPaddingTop(int paddingPx) {
        setPadding(getPaddingLeft(), paddingPx, getPaddingRight(), getPaddingBottom());
    }

    public void setProgressBarShown(boolean shown) {
        mProgress.setVisibility(shown ? VISIBLE : GONE);
    }

    public void setProgressBarColor(ColorStateList color) {
        mProgress.setProgressTintList(color);
        mProgress.setIndeterminateTintList(color);
    }
}
