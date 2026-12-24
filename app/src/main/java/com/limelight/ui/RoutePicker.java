package com.limelight.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.TextView;
import android.widget.Toast;

import com.limelight.R;
import com.limelight.computers.ComputerManagerService;
import com.limelight.nvstream.http.AddressBook;
import com.limelight.nvstream.http.AddressRoutes;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.preferences.AddComputerManually;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

public class RoutePicker {
    public interface Host {
        ComputerManagerService.ComputerManagerBinder getComputerManager();
        void onComputerChanged(ComputerDetails computer);
    }

    private final Activity activity;
    private final Host host;

    private String uuid;
    private AlertDialog picker;
    private AlertDialog editor;

    public RoutePicker(Activity activity, Host host) {
        this.activity = activity;
        this.host = host;
    }

    private static int getLabelId(AddressRoutes.Kind kind) {
        if (kind == null) {
            return R.string.route_auto;
        }

        switch (kind) {
            case HOME:
                return R.string.route_home;
            case TAILSCALE:
                return R.string.route_tailscale;
            default:
                return R.string.route_internet;
        }
    }

    public static String getLabel(Context context, AddressRoutes.Kind kind) {
        return context.getResources().getString(getLabelId(kind));
    }

    public static AddressRoutes.Kind getRouteInUse(ComputerDetails computer) {
        return computer.state == ComputerDetails.State.ONLINE ? computer.getActiveRoute() : null;
    }

    public static boolean isPinnedRouteOffline(ComputerDetails computer) {
        return computer.routeChoice != AddressRoutes.Choice.AUTO &&
                computer.state == ComputerDetails.State.OFFLINE;
    }

    public static String getSummary(Context context, ComputerDetails computer) {
        AddressRoutes.Choice choice = computer.routeChoice;
        AddressRoutes.Kind inUse = getRouteInUse(computer);

        if (isPinnedRouteOffline(computer)) {
            return context.getResources().getString(R.string.route_no_answer, getLabel(context, choice.kind));
        }
        else if (choice == AddressRoutes.Choice.AUTO && inUse != null) {
            return context.getResources().getString(R.string.route_auto_using, getLabel(context, inUse));
        }
        else {
            return getLabel(context, choice.kind);
        }
    }

    private ComputerDetails getComputer() {
        ComputerManagerService.ComputerManagerBinder manager = host.getComputerManager();
        return manager == null ? null : manager.getComputer(uuid);
    }

    private ComputerManagerService.ComputerManagerBinder requireManager() {
        ComputerManagerService.ComputerManagerBinder manager = host.getComputerManager();
        if (manager == null) {
            Toast.makeText(activity, activity.getResources().getString(R.string.error_manager_not_running), Toast.LENGTH_LONG).show();
        }
        return manager;
    }

    private void notifyChanged() {
        ComputerDetails computer = getComputer();
        if (computer != null) {
            host.onComputerChanged(computer);
            refresh(computer);
        }
    }

    public void choose(ComputerDetails computer, AddressRoutes.Choice choice) {
        ComputerManagerService.ComputerManagerBinder manager = requireManager();
        if (manager != null) {
            uuid = computer.uuid;
            manager.setRouteChoice(uuid, choice);
            notifyChanged();
        }
    }

    public void show(final ComputerDetails computer) {
        if (activity.isFinishing() || requireManager() == null) {
            return;
        }

        dismiss();
        uuid = computer.uuid;

        LayoutInflater inflater = LayoutInflater.from(activity);
        View content = inflater.inflate(R.layout.route_picker, null);
        ViewGroup rows = content.findViewById(R.id.route_rows);
        for (final AddressRoutes.Choice choice : AddressRoutes.Choice.values()) {
            View row = inflater.inflate(R.layout.route_picker_row, rows, false);
            row.setTag(choice);
            row.findViewById(R.id.route_choice).setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    picker.dismiss();
                    choose(computer, choice);
                }
            });

            View addButton = row.findViewById(R.id.route_add);
            addButton.setContentDescription(getAddTitle(choice.kind));
            addButton.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showAddAddress(choice.kind);
                }
            });
            rows.addView(row);
        }

        picker = new AlertDialog.Builder(activity)
                .setTitle(activity.getResources().getString(R.string.route_title, computer.name))
                .setView(content)
                .setPositiveButton(R.string.route_add_address, null)
                .setNeutralButton(R.string.route_remove_address, null)
                .create();
        picker.show();

        picker.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAddAddress(null);
            }
        });
        picker.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showRemoveAddress();
            }
        });

        refresh(computer);
        focusRow(computer.routeChoice.kind);
    }

    private void focusRow(final AddressRoutes.Kind kind) {
        final ViewGroup rows = picker.findViewById(R.id.route_rows);
        rows.post(new Runnable() {
            @Override
            public void run() {
                for (int i = 0; i < rows.getChildCount(); i++) {
                    View row = rows.getChildAt(i);
                    if (((AddressRoutes.Choice) row.getTag()).kind == kind) {
                        row.findViewById(R.id.route_choice).requestFocus();
                    }
                }
            }
        });
    }

    public void refresh(ComputerDetails computer) {
        if (picker == null || !picker.isShowing() || !computer.uuid.equals(uuid)) {
            return;
        }

        ViewGroup rows = picker.findViewById(R.id.route_rows);
        for (int i = 0; i < rows.getChildCount(); i++) {
            bindRow(rows.getChildAt(i), computer);
        }

        picker.getButton(DialogInterface.BUTTON_NEUTRAL)
                .setVisibility(getTypedAddresses(computer).isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void bindRow(View row, ComputerDetails computer) {
        AddressRoutes.Choice choice = (AddressRoutes.Choice) row.getTag();
        List<AddressBook.Entry> known = computer.addresses.candidates(choice);
        boolean usable = choice == AddressRoutes.Choice.AUTO || !known.isEmpty();

        View choiceView = row.findViewById(R.id.route_choice);
        choiceView.setEnabled(usable);
        choiceView.setFocusable(usable);

        RadioButton radio = row.findViewById(R.id.route_radio);
        radio.setChecked(choice == computer.routeChoice);
        radio.setEnabled(usable);

        TextView name = row.findViewById(R.id.route_name);
        name.setText(getLabelId(choice.kind));
        name.setEnabled(usable);

        TextView detail = row.findViewById(R.id.route_detail);
        detail.setText(getDetail(computer, choice, known));

        row.findViewById(R.id.route_add).setVisibility(usable ? View.GONE : View.VISIBLE);
    }

    private String getDetail(ComputerDetails computer, AddressRoutes.Choice choice, List<AddressBook.Entry> known) {
        AddressRoutes.Kind inUse = getRouteInUse(computer);

        if (choice == AddressRoutes.Choice.AUTO) {
            return choice == computer.routeChoice && inUse != null ?
                    activity.getResources().getString(R.string.route_auto_detail_using, getLabel(activity, inUse)) :
                    activity.getResources().getString(R.string.route_auto_detail);
        }
        else if (known.isEmpty()) {
            return activity.getResources().getString(R.string.route_no_address);
        }
        else if (choice.kind == inUse) {
            return activity.getResources().getString(R.string.route_in_use, formatAddress(computer.activeAddress));
        }
        else if (choice == computer.routeChoice && isPinnedRouteOffline(computer)) {
            return activity.getResources().getString(R.string.route_no_answer, formatAddress(known.get(0).address));
        }
        else {
            return formatAddress(known.get(0).address);
        }
    }

    private static String formatAddress(ComputerDetails.AddressTuple address) {
        if (address == null) {
            return "";
        }
        return address.port == NvHTTP.DEFAULT_HTTP_PORT ? address.address : address.toString();
    }

    private String getAddTitle(AddressRoutes.Kind kind) {
        return kind == null ? activity.getResources().getString(R.string.route_add_address) :
                activity.getResources().getString(R.string.route_add_title, getLabel(activity, kind));
    }

    private static int getHintId(AddressRoutes.Kind kind) {
        if (kind == null) {
            return R.string.ip_hint;
        }

        switch (kind) {
            case HOME:
                return R.string.route_hint_home;
            case TAILSCALE:
                return R.string.route_hint_tailscale;
            default:
                return R.string.route_hint_internet;
        }
    }

    private void showAddAddress(AddressRoutes.Kind kind) {
        ComputerDetails computer = getComputer();
        if (computer == null) {
            dismiss();
            return;
        }

        View content = LayoutInflater.from(activity).inflate(R.layout.route_add_address, null);
        final EditText addressText = content.findViewById(R.id.route_address);
        addressText.setHint(getHintId(kind));

        AlertDialog.Builder builder = new AlertDialog.Builder(activity)
                .setTitle(getAddTitle(kind))
                .setView(content)
                .setPositiveButton(R.string.route_save, null)
                .setNegativeButton(android.R.string.cancel, null);
        if (computer.serverCert != null) {
            builder.setMessage(activity.getResources().getString(R.string.route_add_msg, computer.name));
        }

        editor = builder.create();
        editor.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        editor.show();
        addressText.requestFocus();

        editor.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveAddress(addressText);
            }
        });
        addressText.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView textView, int actionId, KeyEvent keyEvent) {
                if (actionId == EditorInfo.IME_ACTION_DONE ||
                        (keyEvent != null &&
                                keyEvent.getAction() == KeyEvent.ACTION_DOWN &&
                                keyEvent.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                    saveAddress(addressText);
                    return true;
                }

                return false;
            }
        });
    }

    private void saveAddress(EditText addressText) {
        ComputerManagerService.ComputerManagerBinder manager = requireManager();
        if (manager == null) {
            return;
        }

        URI uri = parseAddress(addressText.getText().toString().trim());
        if (uri == null || !manager.addAddress(uuid, uri.getHost(),
                uri.getPort() == -1 ? NvHTTP.DEFAULT_HTTP_PORT : uri.getPort())) {
            addressText.setError(activity.getResources().getString(R.string.route_add_invalid));
            return;
        }

        AddressRoutes.Kind kind = AddressRoutes.classify(uri.getHost());
        editor.dismiss();
        Toast.makeText(activity, activity.getResources().getString(R.string.route_added,
                getLabel(activity, kind)), Toast.LENGTH_SHORT).show();
        notifyChanged();
        focusRow(kind);
    }

    static URI parseAddress(String input) {
        URI uri = AddComputerManually.parseRawUserInputToUri(input);
        if (uri == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null ||
                (uri.getRawPath() != null && !uri.getRawPath().isEmpty())) {
            return null;
        }
        return uri;
    }

    private static List<AddressBook.Entry> getTypedAddresses(ComputerDetails computer) {
        List<AddressBook.Entry> typed = new ArrayList<>();
        for (AddressBook.Entry entry : computer.addresses.entries()) {
            if (entry.userAdded) {
                typed.add(entry);
            }
        }
        return typed;
    }

    private void showRemoveAddress() {
        ComputerDetails computer = getComputer();
        if (computer == null) {
            dismiss();
            return;
        }

        final List<AddressBook.Entry> typed = getTypedAddresses(computer);
        String[] items = new String[typed.size()];
        for (int i = 0; i < items.length; i++) {
            items[i] = activity.getResources().getString(R.string.route_remove_item,
                    getLabel(activity, typed.get(i).kind), formatAddress(typed.get(i).address));
        }

        editor = new AlertDialog.Builder(activity)
                .setTitle(R.string.route_remove_title)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        ComputerManagerService.ComputerManagerBinder manager = requireManager();
                        if (manager != null) {
                            manager.removeAddress(uuid, typed.get(which).address);
                            notifyChanged();
                        }
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    public void dismiss() {
        if (editor != null) {
            editor.dismiss();
            editor = null;
        }
        if (picker != null) {
            picker.dismiss();
            picker = null;
        }
    }
}
