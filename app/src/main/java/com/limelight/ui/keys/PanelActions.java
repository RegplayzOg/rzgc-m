package com.limelight.ui.keys;

public interface PanelActions {
    boolean isPadOn();

    void setPadOn(boolean on);

    void editPad();

    int getPadOpacity();

    void setPadOpacity(int percent);

    int getLookSpeed();

    void setLookSpeed(int percent);

    boolean isZoomSupported();

    float getZoom();

    void resetZoom();

    boolean isZoomLocked();

    void setZoomLocked(boolean locked);

    void onPanelAreaChanged(int coveredBottomPx);

    void onPanelOpened();
}
