package com.limelight.files;

import java.io.IOException;

public final class Problems {
    public static final String PHONE_FULL = "phone_full";
    public static final String PHONE_WRITE = "phone_write";
    public static final String PHONE_READ = "phone_read";

    public static final class PhoneProblem extends IOException {
        private static final long serialVersionUID = 1L;

        public final String code;

        public PhoneProblem(String code, Throwable cause) {
            super(code, cause);
            this.code = code;
        }
    }

    private Problems() {
    }

    public static String code(Throwable problem) {
        if (problem instanceof RemoteFiles.Refused) {
            return ((RemoteFiles.Refused) problem).code;
        }
        return problem instanceof PhoneProblem ? ((PhoneProblem) problem).code : "";
    }

    public static boolean isFinal(Throwable problem) {
        return problem instanceof RemoteFiles.Refused || problem instanceof PhoneProblem;
    }

    public static String title(String code) {
        switch (code) {
            case RemoteFiles.NO_PERMISSION:
                return "Allow files for this phone";
            case RemoteFiles.NO_FILES:
                return "Update rzgs on the PC";
            case RemoteFiles.NOT_PAIRED:
                return "Not paired any more";
            case "no_user":
                return "Nobody is signed in";
            case "denied":
                return "Windows says no";
            case "not_found":
                return "It's not there any more";
            case "":
                return "Can't reach the PC";
            default:
                return "That didn't work";
        }
    }

    public static String text(String code) {
        switch (code) {
            case RemoteFiles.NO_PERMISSION:
                return "On the PC, open the rzgs app, go to Devices, choose this phone and turn on "
                        + "\"Open and download files from this PC\". To send files too, turn on \"Send files to this PC\". Then try again.";
            case RemoteFiles.NO_FILES:
                return "The streaming app on this PC can't share files yet. Install the newest rzgs there, then try again.";
            case RemoteFiles.NOT_PAIRED:
                return "The PC doesn't know this phone any more. Pair it again first.";
            case "no_user":
                return "Sign in to Windows on the PC, then try again.";
            case "denied":
                return "Your Windows account isn't allowed to do that here.";
            case "read_only":
                return "That drive is write-protected.";
            case "in_use":
                return "Another program on the PC is using it. Close that program and try again.";
            case "exists":
                return "Something with that name is already there.";
            case "disk_full":
                return "There isn't enough free space on that drive.";
            case "not_found":
                return "It was moved, renamed or deleted on the PC.";
            case "not_ready":
                return "There's no disc or drive in there right now.";
            case "bad_name":
                return "Windows doesn't allow that name.";
            case "cloud":
                return "The file is only online, and OneDrive on the PC can't fetch it right now.";
            case "inside_itself":
                return "A folder can't go inside itself.";
            case "same_place":
                return "It's already in this folder.";
            case "no_recycle_bin":
                return "That drive has no Recycle Bin.";
            case "no_program":
                return "The PC has no program for that kind of file.";
            case "cancelled":
                return "Cancelled.";
            case RemoteFiles.CHANGED:
                return "The file changed on the PC in the meantime. Try again.";
            case PHONE_FULL:
                return "Your phone doesn't have enough free space.";
            case PHONE_WRITE:
                return "Your phone couldn't save the file.";
            case PHONE_READ:
                return "Your phone couldn't read the file.";
            case "":
                return "Check that the PC is on and that this phone is connected to it.";
            default:
                return "The PC couldn't finish that. Try again.";
        }
    }

    public static String text(Throwable problem) {
        return text(code(problem));
    }
}
