package com.bluemoon.recovery;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.regex.Pattern;

/** Sends one-time passwords through Twilio Programmable Messaging. */
public final class TwilioSmsSender implements RecoveryService.SmsSender {
    private static final String ENDPOINT = "https://api.twilio.com/2010-04-01/Accounts/";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);
    private static final String BODY_PREFIX = "Mã đặt lại mật khẩu BlueMoon của bạn là ";
    private static final String BODY_SUFFIX = ". Không chia sẻ mã này với người khác.";
    private static final Pattern ACCOUNT_SID = Pattern.compile("AC[0-9a-fA-F]{32}");
    private static final Pattern MESSAGING_SID = Pattern.compile("MG[0-9a-fA-F]{32}");
    private static final Pattern LOCAL_PHONE = Pattern.compile("0\\d{9}");
    private static final Pattern E164_PHONE = Pattern.compile("\\+[1-9]\\d{1,14}");

    private final URI messagesUri;
    private final String authorization;
    private final String messagingServiceSid;
    private final HttpClient client;

    /** @throws IllegalStateException when a required environment variable is absent or invalid */
    public TwilioSmsSender() {
        String accountSid = System.getenv("TWILIO_ACCOUNT_SID");
        String authToken = System.getenv("TWILIO_AUTH_TOKEN");
        messagingServiceSid = System.getenv("TWILIO_MESSAGING_SERVICE_SID");
        if (!validAccountSid(accountSid) || !validAuthToken(authToken) || !validMessagingSid(messagingServiceSid)) {
            throw new IllegalStateException("Missing or invalid Twilio environment configuration.");
        }
        messagesUri = URI.create(ENDPOINT + accountSid + "/Messages.json");
        authorization = "Basic " + Base64.getEncoder()
                .encodeToString((accountSid + ":" + authToken).getBytes(StandardCharsets.UTF_8));
        client = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public static boolean configured() {
        return validAccountSid(System.getenv("TWILIO_ACCOUNT_SID"))
                && validAuthToken(System.getenv("TWILIO_AUTH_TOKEN"))
                && validMessagingSid(System.getenv("TWILIO_MESSAGING_SERVICE_SID"));
    }

    @Override
    public void send(String phone, String otp) throws IOException, InterruptedException {
        String to = toE164(phone);
        if (otp == null || otp.isBlank()) {
            throw new IllegalArgumentException("OTP is required.");
        }
        String form = "To=" + encode(to)
                + "&MessagingServiceSid=" + encode(messagingServiceSid)
                + "&Body=" + encode(BODY_PREFIX + otp + BODY_SUFFIX);
        HttpRequest request = HttpRequest.newBuilder(messagesUri)
                .timeout(REQUEST_TIMEOUT)
                .header("Authorization", authorization)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form, StandardCharsets.UTF_8))
                .build();
        HttpResponse<InputStream> response;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            response.body().close();
        } catch (IOException e) {
            throw new IOException("Twilio SMS request failed.");
        }
        if (response.statusCode() / 100 != 2) {
            throw new IOException("Twilio rejected the SMS with HTTP " + response.statusCode() + ".");
        }
    }

    static String toE164(String phone) {
        String normalized = phone == null ? "" : phone.replaceAll("[\\s().-]", "");
        if (LOCAL_PHONE.matcher(normalized).matches()) {
            normalized = "+84" + normalized.substring(1);
        } else if (normalized.startsWith("+840")) {
            normalized = "+84" + normalized.substring(4);
        }
        if (!E164_PHONE.matcher(normalized).matches()) {
            throw new IllegalArgumentException("Phone must be E.164 or a local 10-digit number.");
        }
        return normalized;
    }

    static boolean validAccountSid(String value) {
        return value != null && ACCOUNT_SID.matcher(value).matches();
    }

    static boolean validMessagingSid(String value) {
        return value != null && MESSAGING_SID.matcher(value).matches();
    }

    static boolean validAuthToken(String value) {
        return value != null && value.matches("[\\x21-\\x7e]+");
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
