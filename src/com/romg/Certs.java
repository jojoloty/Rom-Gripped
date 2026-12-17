package com.romg;

import java.io.*;
import java.util.*;
import org.bouncycastle.asn1.*;
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.*;
import org.bouncycastle.asn1.x9.X9ObjectIdentifiers;
import org.bouncycastle.crypto.*;
import org.bouncycastle.crypto.digests.*;
import org.bouncycastle.crypto.signers.*;
import org.bouncycastle.crypto.util.PublicKeyFactory;
import org.bouncycastle.util.encoders.Base64;

/** Vérification du certificat du serveur avec les racines de cacert.pem. */
class Certs {
    private final Map<X500Name, List<Certificate>> roots = new HashMap<X500Name, List<Certificate>>();

    Certs(InputStream pem) throws IOException {
        BufferedReader r = new BufferedReader(new InputStreamReader(pem, "UTF-8"));
        StringBuilder b = null;
        for (String l; (l = r.readLine()) != null; ) {
            if (l.startsWith("-----BEGIN")) b = new StringBuilder();
            else if (l.startsWith("-----END") && b != null) {
                Certificate c = Certificate.getInstance(Base64.decode(b.toString()));
                List<Certificate> list = roots.get(c.getSubject());
                if (list == null) roots.put(c.getSubject(), list = new ArrayList<Certificate>());
                list.add(c);
                b = null;
            } else if (b != null) b.append(l.trim());
        }
        r.close();
    }

    void check(byte[][] der, String host) throws Exception {
        Certificate[] chain = new Certificate[der.length];
        for (int i = 0; i < der.length; i++) chain[i] = Certificate.getInstance(der[i]);
        Certificate cur = chain[0];
        if (!matches(cur, host)) throw new IOException("Certificat pour un autre site");
        for (int depth = 0; depth < 8; depth++) {
            checkDate(cur);
            List<Certificate> anchors = roots.get(cur.getIssuer());
            if (anchors != null)
                for (Certificate a : anchors)
                    if (signedBy(cur, a)) { checkDate(a); return; }
            Certificate next = null;
            for (int i = 1; i < chain.length && next == null; i++) {
                if (chain[i].getSubject().equals(cur.getIssuer()) && isCa(chain[i]) && signedBy(cur, chain[i]))
                    next = chain[i];
            }
            if (next == null) break;
            cur = next;
        }
        throw new IOException("Certificat non reconnu");
    }

    private static void checkDate(Certificate c) throws IOException {
        Date now = new Date();
        if (now.before(c.getStartDate().getDate()) || now.after(c.getEndDate().getDate()))
            throw new IOException("Certificat expiré (vérifie la date du téléphone)");
    }

    private static boolean isCa(Certificate c) {
        Extensions e = c.getTBSCertificate().getExtensions();
        BasicConstraints bc = e == null ? null : BasicConstraints.fromExtensions(e);
        return bc != null && bc.isCA();
    }

    private static boolean matches(Certificate c, String host) {
        Extensions e = c.getTBSCertificate().getExtensions();
        GeneralNames names = e == null ? null : GeneralNames.fromExtensions(e, Extension.subjectAlternativeName);
        if (names == null) return false;
        for (GeneralName n : names.getNames()) {
            if (n.getTagNo() != GeneralName.dNSName) continue;
            String p = n.getName().toString();
            if (p.equalsIgnoreCase(host)) return true;
            int dot = host.indexOf('.');
            if (p.startsWith("*.") && dot > 0 && p.substring(1).equalsIgnoreCase(host.substring(dot))) return true;
        }
        return false;
    }

    private static boolean signedBy(Certificate c, Certificate issuer) {
        try {
            ASN1ObjectIdentifier alg = c.getSignatureAlgorithm().getAlgorithm();
            Signer s;
            if (alg.equals(PKCSObjectIdentifiers.sha256WithRSAEncryption)) s = new RSADigestSigner(new SHA256Digest());
            else if (alg.equals(PKCSObjectIdentifiers.sha384WithRSAEncryption)) s = new RSADigestSigner(new SHA384Digest());
            else if (alg.equals(PKCSObjectIdentifiers.sha512WithRSAEncryption)) s = new RSADigestSigner(new SHA512Digest());
            else if (alg.equals(X9ObjectIdentifiers.ecdsa_with_SHA256)) s = new DSADigestSigner(new ECDSASigner(), new SHA256Digest());
            else if (alg.equals(X9ObjectIdentifiers.ecdsa_with_SHA384)) s = new DSADigestSigner(new ECDSASigner(), new SHA384Digest());
            else if (alg.equals(X9ObjectIdentifiers.ecdsa_with_SHA512)) s = new DSADigestSigner(new ECDSASigner(), new SHA512Digest());
            else return false;
            s.init(false, PublicKeyFactory.createKey(issuer.getSubjectPublicKeyInfo()));
            byte[] tbs = c.getTBSCertificate().getEncoded("DER");
            s.update(tbs, 0, tbs.length);
            return s.verifySignature(c.getSignature().getOctets());
        } catch (Exception ex) {
            return false;
        }
    }
}
