package com.limelight.files;

public final class TransferText {
    private TransferText() {
    }

    public static String title(Transfers.Summary summary) {
        if (summary.isBusy()) {
            String what = summary.uploading && summary.downloading ? "Moving" : summary.uploading ? "Sending" : "Downloading";
            if (summary.total == 1 && summary.current != null) {
                return what + " " + summary.current;
            }
            return summary.total == 0 ? "Looking through the folder"
                    : what + " " + Math.min(summary.done + summary.failed + 1, summary.total) + " of " + summary.total;
        }
        if (summary.done == 0 && summary.failed > 0) {
            return Sizes.count(summary.failed, "file") + " didn't finish";
        }
        String done = Sizes.count(summary.done, "file")
                + (summary.uploading && summary.downloading ? " moved" : summary.uploading ? " sent to the PC" : " saved to Downloads");
        return summary.failed == 0 ? done : done + ", " + summary.failed + " didn't finish";
    }

    public static String detail(Transfers.Summary summary) {
        StringBuilder out = new StringBuilder();
        out.append(Sizes.size(summary.moved)).append(" of ").append(Sizes.size(summary.size));
        if (summary.bytesPerSecond > 0) {
            out.append("  ·  ").append(Sizes.size(summary.bytesPerSecond)).append("/s");
            long left = Math.max(0, summary.size - summary.moved) / summary.bytesPerSecond;
            out.append("  ·  ").append(Sizes.timeLeft(left));
        }
        return out.toString();
    }

    public static String state(Transfer transfer) {
        switch (transfer.getState()) {
            case WAITING:
                return "Waiting";
            case RUNNING:
                return transfer.kind == Transfer.Kind.FOLDER ? "Looking through the folder"
                        : Sizes.size(transfer.getMoved()) + " of " + Sizes.size(transfer.getSize());
            case DONE:
                return (transfer.kind == Transfer.Kind.UPLOAD ? "Sent to the PC" : "Saved to Downloads")
                        + "  ·  " + Sizes.size(transfer.getSize());
            case CANCELLED:
                return "Cancelled";
            default:
                return Problems.text(transfer.getProblem() == null ? "" : transfer.getProblem());
        }
    }
}
