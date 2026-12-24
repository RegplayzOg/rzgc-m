package com.limelight.nvstream.http;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;

public class AddressBook {
    public static class Entry {
        public final ComputerDetails.AddressTuple address;
        public final AddressRoutes.Kind kind;
        public final boolean userAdded;
        public final boolean learned;

        private Entry(ComputerDetails.AddressTuple address, AddressRoutes.Kind kind, boolean userAdded, boolean learned) {
            this.address = address;
            this.kind = kind;
            this.userAdded = userAdded;
            this.learned = learned;
        }

        private boolean sameSlot(Entry other) {
            return kind == other.kind &&
                    AddressRoutes.family(address.address) == AddressRoutes.family(other.address.address);
        }
    }

    private final List<Entry> entries = new ArrayList<>();

    public synchronized boolean isEmpty() {
        return entries.isEmpty();
    }

    public synchronized List<Entry> entries() {
        return new ArrayList<>(entries);
    }

    public synchronized void add(ComputerDetails.AddressTuple address, boolean userAdded, boolean learned) {
        if (address == null || (!userAdded && !learned)) {
            return;
        }

        AddressRoutes.Kind kind = AddressRoutes.classify(address.address);
        if (kind == null) {
            return;
        }

        ComputerDetails.AddressTuple copy = new ComputerDetails.AddressTuple(address.address, address.port);
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            if (entry.address.equals(copy)) {
                entries.set(i, new Entry(entry.address, kind, entry.userAdded || userAdded, entry.learned || learned));
                return;
            }
        }

        entries.add(new Entry(copy, kind, userAdded, learned));
    }

    public synchronized void merge(List<Entry> incoming) {
        for (int i = entries.size() - 1; i >= 0; i--) {
            Entry own = entries.get(i);
            if (!own.learned || isLearnedIn(incoming, own.address)) {
                continue;
            }

            for (Entry other : incoming) {
                if (other.learned && own.sameSlot(other)) {
                    if (own.userAdded) {
                        entries.set(i, new Entry(own.address, own.kind, true, false));
                    }
                    else {
                        entries.remove(i);
                    }
                    break;
                }
            }
        }

        for (Entry entry : incoming) {
            add(entry.address, entry.userAdded, entry.learned);
        }
    }

    public synchronized ComputerDetails.AddressTuple findUserAddedHost(String host) {
        for (Entry entry : entries) {
            if (entry.userAdded && entry.address.address.equals(host)) {
                return entry.address;
            }
        }
        return null;
    }

    public synchronized boolean hasOtherLearned(ComputerDetails.AddressTuple address) {
        AddressRoutes.Kind kind = AddressRoutes.classify(address.address);
        AddressRoutes.Family family = AddressRoutes.family(address.address);
        for (Entry entry : entries) {
            if (entry.learned && entry.kind == kind && !entry.address.equals(address) &&
                    AddressRoutes.family(entry.address.address) == family) {
                return true;
            }
        }
        return false;
    }

    public void learn(ComputerDetails.AddressTuple address) {
        AddressBook report = new AddressBook();
        report.add(address, false, true);
        merge(report.entries());
    }

    public synchronized boolean remove(ComputerDetails.AddressTuple address) {
        boolean removed = false;
        for (Iterator<Entry> it = entries.iterator(); it.hasNext(); ) {
            if (it.next().address.equals(address)) {
                it.remove();
                removed = true;
            }
        }
        return removed;
    }

    public List<Entry> candidates(AddressRoutes.Choice choice) {
        List<Entry> result = new ArrayList<>();
        for (Entry entry : entries()) {
            if (choice.kind == null || entry.kind == choice.kind) {
                result.add(entry);
            }
        }

        Collections.sort(result, new Comparator<Entry>() {
            @Override
            public int compare(Entry a, Entry b) {
                int order = a.kind.compareTo(b.kind);
                if (order == 0) {
                    order = AddressRoutes.family(a.address.address).compareTo(AddressRoutes.family(b.address.address));
                }
                if (order == 0) {
                    order = Boolean.compare(b.learned, a.learned);
                }
                return order;
            }
        });
        return result;
    }

    private static boolean isLearnedIn(List<Entry> list, ComputerDetails.AddressTuple address) {
        for (Entry entry : list) {
            if (entry.learned && entry.address.equals(address)) {
                return true;
            }
        }
        return false;
    }
}
