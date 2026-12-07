package com.bluemoon.ui;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.PDSignature;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.SignatureOptions;
import org.bouncycastle.cert.jcajce.JcaCertStore;
import org.bouncycastle.cms.CMSException;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedDataGenerator;
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;

public final class AnnualReportSigner {
    private final PrivateKey key;
    private final List<X509Certificate> chain;
    private final String algorithm;

    private AnnualReportSigner(PrivateKey key, List<X509Certificate> chain, String algorithm) {
        this.key = key;
        this.chain = chain;
        this.algorithm = algorithm;
    }

    public static AnnualReportSigner configured() throws IOException {
        String path = System.getenv("BLUEMOON_REPORT_KEYSTORE");
        String password = System.getenv("BLUEMOON_REPORT_KEYSTORE_PASSWORD");
        String alias = System.getenv("BLUEMOON_REPORT_KEY_ALIAS");
        if (path == null && password == null && alias == null) return null;
        if (path == null || path.isBlank() || password == null || password.isEmpty() || alias == null || alias.isBlank()) {
            throw new IOException("Cấu hình ký báo cáo cần đủ đường dẫn PKCS#12, mật khẩu và bí danh khóa.");
        }
        char[] secret = password.toCharArray();
        try {
            return load(Path.of(path), secret, alias);
        } catch (InvalidPathException exception) {
            throw new IOException("Đường dẫn kho khóa ký báo cáo không hợp lệ.");
        } finally {
            Arrays.fill(secret, '\0');
        }
    }

    public static AnnualReportSigner load(Path path, char[] password, String alias) throws IOException {
        try (InputStream input = Files.newInputStream(path)) {
            KeyStore store = KeyStore.getInstance("PKCS12");
            store.load(input, password);
            var certificates = store.getCertificateChain(alias);
            if (certificates == null || certificates.length == 0
                    || !(store.getKey(alias, password) instanceof PrivateKey key)) {
                throw new IOException("Bí danh đã chọn không có khóa riêng và chứng thư ký báo cáo.");
            }
            List<X509Certificate> chain = Arrays.stream(certificates).map(X509Certificate.class::cast).toList();
            X509Certificate signer = chain.getFirst();
            signer.checkValidity();
            boolean[] usage = signer.getKeyUsage();
            if (usage != null && !usage[0] && (usage.length < 2 || !usage[1])) {
                throw new IOException("Chứng thư không cho phép ký tài liệu.");
            }
            String algorithm = switch (key.getAlgorithm()) {
                case "RSA" -> "SHA256withRSA";
                case "EC" -> "SHA256withECDSA";
                default -> throw new IOException("Khóa ký báo cáo phải dùng RSA hoặc EC.");
            };
            return new AnnualReportSigner(key, chain, algorithm);
        } catch (GeneralSecurityException | ClassCastException exception) {
            throw new IOException("Không đọc được chứng thư ký báo cáo hoặc chứng thư đã hết hiệu lực.", exception);
        }
    }

    void sign(Path file) throws IOException {
        byte[] signed;
        try (var document = Loader.loadPDF(file.toFile())) {
            signed = sign(document);
        }
        Files.write(file, signed);
    }

    byte[] sign(byte[] pdf) throws IOException {
        try (var document = Loader.loadPDF(pdf)) {
            return sign(document);
        }
    }

    private byte[] sign(PDDocument document) throws IOException {
        try {
            chain.getFirst().checkValidity();
        } catch (java.security.cert.CertificateException exception) {
            throw new IOException("Chứng thư ký báo cáo không còn hiệu lực.", exception);
        }
        var signed = new ByteArrayOutputStream();
        try (var options = new SignatureOptions()) {
            var signature = new PDSignature();
            signature.setFilter(PDSignature.FILTER_ADOBE_PPKLITE);
            signature.setSubFilter(PDSignature.SUBFILTER_ADBE_PKCS7_DETACHED);
            signature.setName(chain.getFirst().getSubjectX500Principal().getName());
            signature.setSignDate(Calendar.getInstance());
            options.setPreferredSignatureSize(32 * 1024);
            document.addSignature(signature, this::signContent, options);
            document.saveIncremental(signed);
        }
        return signed.toByteArray();
    }

    private byte[] signContent(InputStream content) throws IOException {
        try {
            var generator = new CMSSignedDataGenerator();
            var signer = new JcaContentSignerBuilder(algorithm).build(key);
            var digests = new JcaDigestCalculatorProviderBuilder().build();
            generator.addSignerInfoGenerator(new JcaSignerInfoGeneratorBuilder(digests).build(signer, chain.getFirst()));
            generator.addCertificates(new JcaCertStore(chain));
            return generator.generate(new CMSProcessableByteArray(content.readAllBytes()), false).getEncoded();
        } catch (CMSException | OperatorCreationException | GeneralSecurityException exception) {
            throw new IOException("Không tạo được chữ ký số cho báo cáo năm.", exception);
        }
    }
}
