package com.romg;

import java.io.*;
import java.net.*;
import java.security.SecureRandom;
import java.util.Vector;
import org.bouncycastle.tls.*;
import org.bouncycastle.tls.crypto.impl.bc.BcTlsCrypto;

/** GET HTTPS en TLS 1.2 avec SNI, sans la pile TLS du téléphone. */
class Https {
    interface Progress { void at(long done, long total); }

    static void get(Certs certs, String host, String path, OutputStream out, Progress p) throws Exception {
        Socket sock = new Socket();
        try {
            sock.connect(new InetSocketAddress(host, 443), 20000);
            sock.setSoTimeout(30000);
            TlsClientProtocol tls = new TlsClientProtocol(sock.getInputStream(), sock.getOutputStream());
            tls.connect(client(certs, host));
            OutputStream o = tls.getOutputStream();
            o.write(("GET " + path + " HTTP/1.0\r\nHost: " + host
                    + "\r\nUser-Agent: romg\r\nConnection: close\r\n\r\n").getBytes("US-ASCII"));
            o.flush();
            InputStream in = new BufferedInputStream(tls.getInputStream(), 16384);
            String status = line(in);
            if (status.indexOf(" 200") < 0) throw new IOException("Réponse : " + status);
            long total = -1;
            for (String h; (h = line(in)).length() > 0; )
                if (h.toLowerCase().startsWith("content-length:")) total = Long.parseLong(h.substring(15).trim());
            if (total < 0) throw new IOException("Taille inconnue");
            byte[] buf = new byte[8192];
            long done = 0;
            while (done < total) {
                int n = in.read(buf);
                if (n < 0) throw new IOException("Téléchargement coupé");
                out.write(buf, 0, n);
                done += n;
                if (p != null) p.at(done, total);
            }
        } finally {
            sock.close();
        }
    }

    private static String line(InputStream in) throws IOException {
        StringBuilder s = new StringBuilder();
        int c;
        while ((c = in.read()) >= 0 && c != '\n') if (c != '\r') s.append((char) c);
        return s.toString();
    }

    private static TlsClient client(final Certs certs, final String host) {
        return new DefaultTlsClient(new BcTlsCrypto(new SecureRandom())) {
            protected ProtocolVersion[] getSupportedVersions() {
                return new ProtocolVersion[] { ProtocolVersion.TLSv12 };
            }
            protected Vector getSNIServerNames() {
                Vector<ServerName> v = new Vector<ServerName>();
                try { v.add(new ServerName((short) 0, host.getBytes("US-ASCII"))); }
                catch (UnsupportedEncodingException e) { throw new RuntimeException(e); }
                return v;
            }
            public TlsAuthentication getAuthentication() {
                return new TlsAuthentication() {
                    public void notifyServerCertificate(TlsServerCertificate sc) throws IOException {
                        try {
                            org.bouncycastle.tls.crypto.TlsCertificate[] list = sc.getCertificate().getCertificateList();
                            byte[][] der = new byte[list.length][];
                            for (int i = 0; i < list.length; i++) der[i] = list[i].getEncoded();
                            certs.check(der, host);
                        } catch (Exception e) {
                            throw new TlsFatalAlert(AlertDescription.bad_certificate, e);
                        }
                    }
                    public TlsCredentials getClientCredentials(CertificateRequest r) { return null; }
                };
            }
        };
    }
}
