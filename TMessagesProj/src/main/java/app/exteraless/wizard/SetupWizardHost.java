package app.exteraless.wizard;

/**
 * Host contract between {@link SetupWizardController} / {@link SetupWizardApplier} and
 * {@link org.telegram.ui.LaunchActivity}, keeping Commit C4 cleanly decoupled from LaunchActivity
 * internals so every commit builds standalone.
 */
public interface SetupWizardHost {

    /** Returns true when no security, legal, blocking-update, intent, or fragment transition blocks display. */
    boolean canShowSetupWizard();

    /** Returns true while an ActionBarLayout transition animation is momentarily blocking auto-display. */
    default boolean isLayoutTransitionInProgress() {
        return false;
    }

    /** Rebuilds underlying layouts once while the wizard overlay still covers the screen. */
    void rebuildAllLayoutsAfterWizard(boolean fontChanged);

    /** Notifies the host whenever the fullscreen overlay attaches or finishes dismissing. */
    void onWizardVisibilityChanged(boolean showing);
}
