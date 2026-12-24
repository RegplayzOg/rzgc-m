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
import com.limelight.ui.RoutePicker;

import java.util.Collections;
import java.util.Comparator;

public class PcGridAdapter extends GenericGridAdapter<PcView.ComputerObject> {
    public interface RouteClickListener {
        void onRouteClick(PcView.ComputerObject computer);
        void onSwitchToAutoClick(PcView.ComputerObject computer);
    }

    private final RouteClickListener routeClickListener;

    public PcGridAdapter(Context context, PreferenceConfiguration prefs, RouteClickListener routeClickListener) {
        super(context, getLayoutIdForPreferences(prefs));
        this.routeClickListener = routeClickListener;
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
        imgView.setImageResource(R.drawable.ic_computer);
        if (obj.shownDetails.state == ComputerDetails.State.ONLINE) {
            imgView.setAlpha(1.0f);
        }
        else {
            imgView.setAlpha(0.4f);
        }

        if (obj.shownDetails.state == ComputerDetails.State.UNKNOWN) {
            prgView.setVisibility(View.VISIBLE);
        }
        else {
            prgView.setVisibility(View.INVISIBLE);
        }

        txtView.setText(obj.shownDetails.name);
        if (obj.shownDetails.state == ComputerDetails.State.ONLINE) {
            txtView.setAlpha(1.0f);
        }
        else {
            txtView.setAlpha(0.4f);
        }

        if (obj.shownDetails.state == ComputerDetails.State.OFFLINE) {
            overlayView.setImageResource(R.drawable.ic_pc_offline);
            overlayView.setAlpha(0.4f);
            overlayView.setVisibility(View.VISIBLE);
        }
        // We must check if the status is exactly online and unpaired
        // to avoid colliding with the loading spinner when status is unknown
        else if (obj.shownDetails.state == ComputerDetails.State.ONLINE &&
                obj.shownDetails.pairState == PairingManager.PairState.NOT_PAIRED) {
            overlayView.setImageResource(R.drawable.ic_lock);
            overlayView.setAlpha(1.0f);
            overlayView.setVisibility(View.VISIBLE);
        }
        else {
            overlayView.setVisibility(View.GONE);
        }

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
                routeClickListener.onRouteClick(obj);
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
                routeClickListener.onSwitchToAutoClick(obj);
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
