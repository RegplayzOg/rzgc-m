package com.limelight.files;

import android.content.Context;
import android.content.Intent;

import com.limelight.Game;
import com.limelight.binding.PlatformBinding;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvHTTP;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.cert.CertificateEncodingException;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;

public class PcLink {
    public final String uuid;
    public final String name;
    private final String host;
    private final int port;
    private final int httpsPort;
    private final byte[] certificate;
    private RemoteFiles files;

    protected PcLink(String uuid, String name, String host, int port, int httpsPort, byte[] certificate) {
        this.uuid = uuid == null ? "" : uuid;
        this.name = name == null ? "PC" : name;
        this.host = host;
        this.port = port;
        this.httpsPort = httpsPort;
        this.certificate = certificate;
    }

    public static void describe(Intent intent, ComputerDetails computer) {
        intent.putExtra(Game.EXTRA_HOST, computer.activeAddress.address);
        intent.putExtra(Game.EXTRA_PORT, computer.activeAddress.port);
        intent.putExtra(Game.EXTRA_HTTPS_PORT, computer.httpsPort);
        intent.putExtra(Game.EXTRA_PC_UUID, computer.uuid);
        intent.putExtra(Game.EXTRA_PC_NAME, computer.name);
        try {
            if (computer.serverCert != null) {
                intent.putExtra(Game.EXTRA_SERVER_CERT, computer.serverCert.getEncoded());
            }
        } catch (CertificateEncodingException e) {
            e.printStackTrace();
        }
    }

    public static void copy(Intent from, Intent to) {
        to.putExtra(Game.EXTRA_HOST, from.getStringExtra(Game.EXTRA_HOST));
        to.putExtra(Game.EXTRA_PORT, from.getIntExtra(Game.EXTRA_PORT, NvHTTP.DEFAULT_HTTP_PORT));
        to.putExtra(Game.EXTRA_HTTPS_PORT, from.getIntExtra(Game.EXTRA_HTTPS_PORT, 0));
        to.putExtra(Game.EXTRA_PC_UUID, from.getStringExtra(Game.EXTRA_PC_UUID));
        to.putExtra(Game.EXTRA_PC_NAME, from.getStringExtra(Game.EXTRA_PC_NAME));
        to.putExtra(Game.EXTRA_SERVER_CERT, from.getByteArrayExtra(Game.EXTRA_SERVER_CERT));
    }

    public static PcLink read(Intent intent) {
        return new PcLink(intent.getStringExtra(Game.EXTRA_PC_UUID), intent.getStringExtra(Game.EXTRA_PC_NAME),
                intent.getStringExtra(Game.EXTRA_HOST), intent.getIntExtra(Game.EXTRA_PORT, NvHTTP.DEFAULT_HTTP_PORT),
                intent.getIntExtra(Game.EXTRA_HTTPS_PORT, 0), intent.getByteArrayExtra(Game.EXTRA_SERVER_CERT));
    }

    public synchronized RemoteFiles files(Context context) throws IOException {
        if (files == null) {
            X509Certificate pinned = null;
            try {
                if (certificate != null) {
                    pinned = (X509Certificate) CertificateFactory.getInstance("X.509")
                            .generateCertificate(new ByteArrayInputStream(certificate));
                }
            } catch (CertificateException e) {
                throw new IOException(e);
            }
            files = new NvHTTP(new ComputerDetails.AddressTuple(host, port), httpsPort, "", pinned,
                    PlatformBinding.getCryptoProvider(context.getApplicationContext())).createFilesClient();
        }
        return files;
    }
}
