package com.limelight.ui.files.pdf;

import android.content.Context;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.os.Build;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

final class PdfLibrary {
    static final Object LOCK = new Object();

    private static final List<PdfRenderer> keptOpen = new ArrayList<>();

    private PdfLibrary() {
    }

    static PdfRenderer open(Context context, ParcelFileDescriptor file) throws IOException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return new PdfRenderer(file);
        }
        PdfRenderer blank = blank(new File(context.getCacheDir(), "blank.pdf"));
        keptOpen.add(blank);
        PdfRenderer out = new PdfRenderer(file);
        keptOpen.remove(blank);
        blank.close();
        return out;
    }

    private static PdfRenderer blank(File file) throws IOException {
        PdfDocument document = new PdfDocument();
        try (OutputStream out = new FileOutputStream(file)) {
            document.finishPage(document.startPage(new PdfDocument.PageInfo.Builder(10, 10, 1).create()));
            document.writeTo(out);
        } finally {
            document.close();
        }
        ParcelFileDescriptor source = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
        if (!file.delete()) {
            file.deleteOnExit();
        }
        return new PdfRenderer(source);
    }
}
