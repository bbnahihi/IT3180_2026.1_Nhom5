package com.bluemoon.notification;

import com.bluemoon.config.Database;
import com.bluemoon.config.DatabaseBootstrap;
import com.bluemoon.dao.ResidentNoticeRepository;
import com.bluemoon.model.ResidentNotice.EmailDelivery;
import com.bluemoon.model.ResidentNotice.EmailStatus;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;

import java.sql.SQLException;
import java.text.NumberFormat;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Properties;

public final class NoticeEmailWorker {
    private NoticeEmailWorker() {}

    public static void main(String[] args) throws Exception {
        String host = required("BLUEMOON_SMTP_HOST");
        String port = System.getenv().getOrDefault("BLUEMOON_SMTP_PORT", "587");
        if (!port.matches("[0-9]{1,5}") || Integer.parseInt(port) < 1 || Integer.parseInt(port) > 65535) {
            throw new IllegalStateException("BLUEMOON_SMTP_PORT phải là cổng SMTP hợp lệ.");
        }
        String user = required("BLUEMOON_SMTP_USER");
        String password = required("BLUEMOON_SMTP_PASSWORD");
        InternetAddress from;
        try {
            from = mailbox(required("BLUEMOON_SMTP_FROM"));
        } catch (AddressException exception) {
            throw new IllegalStateException("BLUEMOON_SMTP_FROM phải là một địa chỉ email hợp lệ.");
        }
        Session session = smtpSession(host, port);
        var database = new Database();
        new DatabaseBootstrap(database).initialize();
        var repository = new ResidentNoticeRepository(database);
        var logger = System.getLogger(NoticeEmailWorker.class.getName());
        logger.log(System.Logger.Level.INFO, "Dịch vụ gửi email BlueMoon đang chạy.");
        while (!Thread.currentThread().isInterrupted()) {
            try {
                var next = repository.claimEmail();
                if (next.isPresent()) {
                    var delivery = next.get();
                    repository.finishEmail(delivery.id(), deliver(session, user, password, from, delivery));
                    continue;
                }
            } catch (SQLException exception) {
                logger.log(System.Logger.Level.WARNING, "Không cập nhật được hàng đợi email BlueMoon.");
            }
            Thread.sleep(2000);
        }
    }

    static Session smtpSession(String host, String port) {
        Properties properties = new Properties();
        properties.setProperty("mail.smtp.host", host);
        properties.setProperty("mail.smtp.port", port);
        properties.setProperty("mail.smtp.auth", "true");
        properties.setProperty("mail.smtp.starttls.required", "true");
        properties.setProperty("mail.smtp.ssl.checkserveridentity", "true");
        properties.setProperty("mail.smtp.connectiontimeout", "10000");
        properties.setProperty("mail.smtp.timeout", "10000");
        properties.setProperty("mail.smtp.writetimeout", "10000");
        properties.setProperty("mail.smtp.quitwait", "false");
        return Session.getInstance(properties);
    }

    static EmailStatus deliver(Session session, String user, String password, InternetAddress from, EmailDelivery delivery) {
        Transport transport = null;
        boolean submitting = false;
        try {
            var message = new MimeMessage(session);
            message.setFrom(from);
            message.setRecipient(Message.RecipientType.TO, mailbox(delivery.address()));
            message.setSubject("BlueMoon | Thông báo kỳ thu " + delivery.period(), "UTF-8");
            String amount = NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(delivery.amount());
            String due = delivery.dueOn().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
            message.setText("""
                    Thông báo thu phí BlueMoon

                    Căn hộ %s
                    Kỳ thu %s
                    Tổng tiền lúc phát hành %s VND
                    Hạn nộp %s

                    Mở Phí & công nợ trong BlueMoon để xem từng khoản và số dư hiện tại.
                    """.formatted(delivery.apartmentCode(), delivery.period(), amount, due), "UTF-8");
            message.saveChanges();
            transport = session.getTransport("smtp");
            transport.connect(user, password);
            submitting = true;
            transport.sendMessage(message, message.getAllRecipients());
            return EmailStatus.ACCEPTED;
        } catch (MessagingException exception) {
            return !submitting || confirmedRejection(exception) ? EmailStatus.FAILED : EmailStatus.UNKNOWN;
        } finally {
            if (transport != null) {
                try {
                    transport.close();
                } catch (MessagingException ignored) {
                    // A disconnect during QUIT cannot undo an accepted message.
                }
            }
        }
    }

    private static boolean confirmedRejection(MessagingException exception) {
        for (Exception failure = exception; failure != null; ) {
            int code = switch (failure) {
                case SMTPSendFailedException send -> send.getReturnCode();
                case SMTPAddressFailedException address -> address.getReturnCode();
                default -> 0;
            };
            if (code >= 400 && code < 600) return true;
            failure = failure instanceof MessagingException mail ? mail.getNextException() : null;
        }
        return false;
    }

    private static InternetAddress mailbox(String value) throws AddressException {
        var address = new InternetAddress(value, true);
        address.validate();
        if (address.isGroup() || !value.equals(address.getAddress()) || !value.contains("@")) {
            throw new AddressException("Cần một địa chỉ email duy nhất.");
        }
        return address;
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalStateException("Thiếu cấu hình " + name + ".");
        return value;
    }
}
