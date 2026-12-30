package com.limelight.ui.keys;

import java.util.List;

public interface PanelActions {
    boolean isPadOn();

    void setPadOn(boolean on);

    void editPad();

    List<String> getLoadouts();

    int getLoadout();

    void selectLoadout(int index);

    List<String> getLoadoutPresets();

    boolean canAddLoadout();

    void addLoadout(int preset);

    void copyLoadout();

    void renameLoadout(String name);

    boolean canRemoveLoadout();

    void removeLoadout();

    int getPadOpacity();

    void setPadOpacity(int percent);

    int getLookSpeed();

    void setLookSpeed(int percent);

    boolean isTouchClickOn();

    void setTouchClickOn(boolean on);

    boolean isZoomSupported();

    float getZoom();

    void resetZoom();

    boolean isZoomLocked();

    void setZoomLocked(boolean locked);

    void onPanelAreaChanged(int coveredBottomPx);

    void onPanelOpened();

    void browseFiles();
}
