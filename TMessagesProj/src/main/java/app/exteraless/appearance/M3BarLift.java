package app.exteraless.appearance;

import android.view.View;

import androidx.recyclerview.widget.RecyclerView;

import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.SectionsScrollView;

/** Fill of a Material 3 top bar: none at the top of the page, the raised tone once the page is under it. */
public final class M3BarLift {

    private final View bar;
    private final AnimatedFloat lift;
    private View page;
    private boolean lastScrolled;

    public M3BarLift(View bar) {
        this.bar = bar;
        lift = new AnimatedFloat(bar, 180, CubicBezierInterpolator.EASE_OUT);
    }

    public void follow(View page) {
        if (this.page == page) {
            return;
        }
        this.page = page;
        if (page instanceof RecyclerView) {
            ((RecyclerView) page).addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override
                public void onScrolled(RecyclerView view, int dx, int dy) {
                    check(view);
                }
            });
        } else if (page instanceof SectionsScrollView) {
            ((SectionsScrollView) page).onScroll(() -> check(page));
        }
        bar.invalidate();
    }

    public boolean isFollowing() {
        return page != null;
    }

    private void check(View scrolledPage) {
        final boolean scrolled = scrolledPage.canScrollVertically(-1);
        if (scrolledPage == page && lastScrolled != scrolled) {
            lastScrolled = scrolled;
            bar.invalidate();
        }
    }

    /** 0: the page shows through, 1: raised. A bar without a page to follow is always raised. */
    public float get() {
        return lift.set(page == null || page.canScrollVertically(-1));
    }
}
