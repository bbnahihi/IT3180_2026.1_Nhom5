package com.bluemoon.recovery;

import com.bluemoon.config.Database;
import com.bluemoon.dao.RecoveryRepository;
import com.bluemoon.service.AccountService;
import com.bluemoon.service.ContactInfo;
import org.mindrot.jbcrypt.BCrypt;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class RecoveryService implements AutoCloseable {
    public static final String DEMO_OTP = "111111";
    private static final String MAC_ALGORITHM = "HmacSHA256";
    private static final System.Logger LOG = System.getLogger(RecoveryService.class.getName());
    private final RecoveryRepository repository;
    private final SecretKeySpec key;
    private final SmsSender sender;
    private final boolean demo;
    private final SecureRandom random = new SecureRandom();
    private final ThreadPoolExecutor delivery = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(8), Thread.ofPlatform().daemon().name("recovery-sms-", 0).factory());

    public RecoveryService(Database database, byte[] hmacKey, SmsSender sender) {
        this(database, hmacKey, sender, false);
    }

    public static RecoveryService localDemo(Database database) {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        return new RecoveryService(database, key, (phone, otp) -> {}, true);
    }

    private RecoveryService(Database database, byte[] hmacKey, SmsSender sender, boolean demo) {
        this.demo = demo;
        if (hmacKey == null || hmacKey.length < 32) throw new IllegalArgumentException("Recovery key requires 32 bytes or more.");
        this.repository = new RecoveryRepository(Objects.requireNonNull(database));
        this.key = new SecretKeySpec(hmacKey, MAC_ALGORITHM);
        this.sender = Objects.requireNonNull(sender);
    }

    public UUID request(String nationalId, String phone) throws SQLException {
        UUID id = UUID.randomUUID();
        String normalizedId = nationalId == null ? "" : nationalId.strip();
        if (!normalizedId.matches("[0-9]{9}|[0-9]{12}")) return id;
        String recipient;
        try {
            recipient = ContactInfo.normalizePhone(phone);
        } catch (IllegalArgumentException exception) {
            return id;
        }
        String otp = demo ? DEMO_OTP : String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        if (repository.issue(normalizedId, recipient, id, mac(id, otp)) && !demo) {
            try {
                delivery.execute(() -> send(recipient, otp));
            } catch (RejectedExecutionException exception) {
                LOG.log(System.Logger.Level.WARNING, "Recovery SMS queue unavailable.");
            }
        }
        return id;
    }

    public boolean complete(UUID id, String otp, String password, String confirmation) throws SQLException {
        AccountService.validatePassword(password, confirmation);
        if (id == null || otp == null || !otp.matches("[0-9]{6}")) return false;
        return repository.consume(id, mac(id, otp), () -> BCrypt.hashpw(password, BCrypt.gensalt(10)));
    }

    private byte[] mac(UUID id, String otp) {
        try {
            Mac mac = Mac.getInstance(MAC_ALGORITHM);
            mac.init(key);
            return mac.doFinal((id + ":" + otp).getBytes(StandardCharsets.US_ASCII));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Cannot initialize recovery authentication.", exception);
        }
    }

    private void send(String phone, String otp) {
        try {
            sender.send(phone, otp);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException exception) {
            LOG.log(System.Logger.Level.WARNING, "Recovery SMS could not be sent.");
        }
    }

    @Override public void close() {
        delivery.shutdownNow();
    }

    @FunctionalInterface
    public interface SmsSender {
        void send(String phone, String otp) throws IOException, InterruptedException;
    }
}
