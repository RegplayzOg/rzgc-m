package com.limelight.grid;

import android.content.Context;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.limelight.PcView;
import com.limelight.R;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.PairingManager;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.ui.MoonView;
import com.limelight.ui.Night;
import com.limelight.ui.RoutePicker;

import java.util.Collections;
import java.util.Comparator;

public class PcGridAdapter extends GenericGridAdapter<PcView.ComputerObject> {
    public interface CardListener {
        void onRouteClick(PcView.ComputerObject computer);
        void onSwitchToAutoClick(PcView.ComputerObject computer);
        void onOpenClick(PcView.ComputerObject computer);
        void onFilesClick(PcView.ComputerObject computer);
        void onMoreClick(PcView.ComputerObject computer, View card);
    }

    private final CardListener cardListener;

    public PcGridAdapter(Context context, PreferenceConfiguration prefs, CardListener cardListener) {
        super(context, getLayoutIdForPreferences(prefs));
        this.cardListener = cardListener;
    }

    private static int getLayoutIdForPreferences(PreferenceConfiguration prefs) {
        return R.layout.pc_grid_item;
    }

    public void updateLayoutWithPreferences(Context context, PreferenceConfiguration prefs) {
        // This will trigger the view to reload with the new layout
        setLayoutId(getLayoutIdForPreferences(prefs));
    }

    public void addComputer(PcView.ComputerObject computer) {
        itemList.add(computer);
        sortList();
    }

    private void sortList() {
        Collections.sort(itemList, new Comparator<PcView.ComputerObject>() {
            @Override
            public int compare(PcView.ComputerObject lhs, PcView.ComputerObject rhs) {
                return lhs.details.name.toLowerCase().compareTo(rhs.details.name.toLowerCase());
            }
        });
    }

    public boolean removeComputer(PcView.ComputerObject computer) {
        return itemList.remove(computer);
    }

    @Override
    public void populateView(View parentView, ImageView imgView, ProgressBar prgView, TextView txtView, ImageView overlayView, PcView.ComputerObject obj) {
        final ComputerDetails.State state = obj.shownDetails.state;
        final boolean paired = obj.shownDetails.pairState == PairingManager.PairState.PAIRED;
        final boolean online = state == ComputerDetails.State.ONLINE;
        MoonView moon = (MoonView) imgView;
        int status;
        int action;
        if (state == ComputerDetails.State.UNKNOWN) {
            moon.search();
            status = R.string.pc_status_searching;
            action = R.string.pc_wait;
        }
        else if (!online) {
            moon.show(0);
            status = R.string.pc_status_offline;
            action = R.string.pc_wake;
        }
        else if (!paired) {
            moon.show(0.5f);
            status = R.string.pc_status_unpaired;
            action = R.string.pc_pair;
        }
        else {
            moon.show(1);
            boolean running = obj.shownDetails.runningGameId != 0;
            status = running ? R.string.pc_status_running : R.string.pc_status_ready;
            action = running ? R.string.pc_continue : R.string.pc_open;
        }

        prgView.setVisibility(View.GONE);
        txtView.setText(obj.shownDetails.name);
        if (online && !paired) {
            overlayView.setImageResource(R.drawable.ic_lock);
            overlayView.setVisibility(View.VISIBLE);
        }
        else {
            overlayView.setVisibility(View.GONE);
        }

        ((TextView) parentView.findViewById(R.id.grid_status)).setText(status);
        TextView open = parentView.findViewById(R.id.grid_open);
        open.setText(action);
        open.setEnabled(state != ComputerDetails.State.UNKNOWN);
        open.setBackgroundResource(online ? R.drawable.button_moon : R.drawable.button_quiet);
        open.setTextColor(online ? Night.INK : state == ComputerDetails.State.UNKNOWN ? Night.DIM : Night.TEXT);
        open.setOnClickListener(v -> cardListener.onOpenClick(obj));
        View files = parentView.findViewById(R.id.grid_files);
        files.setVisibility(online && paired ? View.VISIBLE : View.GONE);
        files.setOnClickListener(v -> cardListener.onFilesClick(obj));
        parentView.findViewById(R.id.grid_more).setOnClickListener(v -> cardListener.onMoreClick(obj, parentView));

        populateRoute(parentView, obj);
    }

    private void populateRoute(View parentView, final PcView.ComputerObject obj) {
        String summary = RoutePicker.getSummary(context, obj.shownDetails);

        TextView routeView = parentView.findViewById(R.id.grid_route);
        routeView.setText(summary);
        routeView.setContentDescription(context.getResources().getString(R.string.route_button_description, summary));
        routeView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cardListener.onRouteClick(obj);
            }
        });

        View autoView = parentView.findViewById(R.id.grid_route_auto);
        if (RoutePicker.isPinnedRouteOffline(obj.shownDetails)) {
            autoView.setVisibility(View.VISIBLE);
        }
        else {
            autoView.setVisibility(isAnyPinnedRouteOffline() ? View.INVISIBLE : View.GONE);
        }
        autoView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cardListener.onSwitchToAutoClick(obj);
            }
        });
    }

    private boolean isAnyPinnedRouteOffline() {
        for (PcView.ComputerObject computer : itemList) {
            if (RoutePicker.isPinnedRouteOffline(computer.shownDetails)) {
                return true;
            }
        }
        return false;
    }
}
