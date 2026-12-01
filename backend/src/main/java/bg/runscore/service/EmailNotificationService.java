package bg.runscore.service;

import bg.runscore.dto.PrivacyRemovalRequestDto;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Sends transactional account emails (verification & password reset) over HTTPS
 * using Resend (RESEND_API_KEY) or Brevo (BREVO_API_KEY) free-tier APIs so it
 * works reliably on Render Free Tier without SMTP port blocks or credit cards.
 */
@Service
public class EmailNotificationService {

    private static final Logger log = LoggerFactory.getLogger(EmailNotificationService.class);
    private static final String RESEND_API_URL = "https://api.resend.com/emails";
    private static final String BREVO_API_URL = "https://api.brevo.com/v3/smtp/email";

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String resendApiKey;
    private final String brevoApiKey;
    private final String fromEmail;
    private final String frontendUrl;

    public EmailNotificationService(
            ObjectMapper objectMapper,
            @Value("${app.mail.resend-api-key:}") String resendApiKey,
            @Value("${app.mail.brevo-api-key:}") String brevoApiKey,
            @Value("${app.mail.from-email:RunHub Bulgaria <onboarding@resend.dev>}") String fromEmail,
            @Value("${app.frontend-url:http://localhost:5173}") String frontendUrl
    ) {
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        this.resendApiKey = resendApiKey != null ? resendApiKey.trim() : "";
        this.brevoApiKey = brevoApiKey != null ? brevoApiKey.trim() : "";
        this.fromEmail = fromEmail != null && !fromEmail.isBlank()
                ? fromEmail.trim()
                : "RunHub Bulgaria <onboarding@resend.dev>";
        this.frontendUrl = frontendUrl != null ? frontendUrl.replaceAll("/+$", "") : "http://localhost:5173";
    }

    public boolean isConfigured() {
        return !resendApiKey.isEmpty() || !brevoApiKey.isEmpty();
    }

    public boolean sendVerificationEmail(String toEmail, String displayName, String code) {
        String encodedEmail = URLEncoder.encode(toEmail, StandardCharsets.UTF_8);
        String verifyLink = frontendUrl + "/?verifyEmail=" + encodedEmail + "&code=" + code;

        String subject = "Verify your RunHub email — code " + code;
        String safeName = escapeHtml(displayName != null && !displayName.isBlank() ? displayName : "Runner");
        String html = """
                <div style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; max-width: 480px; margin: 0 auto; padding: 24px; color: #171717;">
                  <div style="font-size: 18px; font-weight: 800; color: #FC4C02; margin-bottom: 12px;">RunHub Bulgaria</div>
                  <h2 style="margin: 0 0 8px; font-size: 20px;">Verify your email address</h2>
                  <p style="margin: 0 0 18px; font-size: 14px; color: #525252;">
                    Hi %s, enter this 6-digit code in RunHub to confirm your email and unlock runner profile claiming:
                  </p>
                  <div style="background: #F5F6F8; border: 1px solid #E5E5E5; border-radius: 12px; padding: 16px; text-align: center; font-family: monospace; font-size: 32px; font-weight: 800; letter-spacing: 6px; color: #171717;">
                    %s
                  </div>
                  <p style="margin: 18px 0; text-align: center;">
                    <a href="%s" style="display: inline-block; background: #FC4C02; color: #FFFFFF; text-decoration: none; font-weight: 700; font-size: 14px; padding: 11px 22px; border-radius: 10px;">
                      Verify Email Now
                    </a>
                  </p>
                  <p style="margin: 0; font-size: 12px; color: #737373;">
                    This code expires in 30 minutes. If you didn&apos;t create a RunHub account, you can safely ignore this email.
                  </p>
                </div>
                """.formatted(safeName, code, verifyLink);

        String text = "Hi " + (displayName != null ? displayName : "Runner")
                + ",\n\nYour RunHub verification code is: " + code
                + "\n\nOr click here to verify: " + verifyLink
                + "\n\nThis code expires in 30 minutes.";

        return send(toEmail, subject, html, text);
    }

    public boolean sendPasswordResetEmail(String toEmail, String displayName, String code) {
        String encodedEmail = URLEncoder.encode(toEmail, StandardCharsets.UTF_8);
        String resetLink = frontendUrl + "/?resetEmail=" + encodedEmail + "&code=" + code;

        String subject = "Reset your RunHub password — code " + code;
        String safeName = escapeHtml(displayName != null && !displayName.isBlank() ? displayName : "Runner");
        String html = """
                <div style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; max-width: 480px; margin: 0 auto; padding: 24px; color: #171717;">
                  <div style="font-size: 18px; font-weight: 800; color: #FC4C02; margin-bottom: 12px;">RunHub Bulgaria</div>
                  <h2 style="margin: 0 0 8px; font-size: 20px;">Reset your password</h2>
                  <p style="margin: 0 0 18px; font-size: 14px; color: #525252;">
                    Hi %s, use the 6-digit code below to choose a new password for your RunHub account:
                  </p>
                  <div style="background: #F5F6F8; border: 1px solid #E5E5E5; border-radius: 12px; padding: 16px; text-align: center; font-family: monospace; font-size: 32px; font-weight: 800; letter-spacing: 6px; color: #171717;">
                    %s
                  </div>
                  <p style="margin: 18px 0; text-align: center;">
                    <a href="%s" style="display: inline-block; background: #171717; color: #FFFFFF; text-decoration: none; font-weight: 700; font-size: 14px; padding: 11px 22px; border-radius: 10px;">
                      Reset Password
                    </a>
                  </p>
                  <p style="margin: 0; font-size: 12px; color: #737373;">
                    This code expires in 20 minutes. If you didn&apos;t request a password reset, you can safely ignore this email.
                  </p>
                </div>
                """.formatted(safeName, code, resetLink);

        String text = "Hi " + (displayName != null ? displayName : "Runner")
                + ",\n\nYour RunHub password reset code is: " + code
                + "\n\nOr click here to reset your password: " + resetLink
                + "\n\nThis code expires in 20 minutes.";

        return send(toEmail, subject, html, text);
    }

    public boolean sendPrivacyRemovalNotification(String toEmail, PrivacyRemovalRequestDto request) {
        String profileUrl = frontendUrl + "/runners/" + request.runnerSlug();
        String reviewUrl = frontendUrl + "/timing";
        String runnerName = request.runnerName() != null ? request.runnerName() : request.runnerSlug();
        String reason = request.reason() != null && !request.reason().isBlank() ? request.reason().trim() : "—";

        String subject = "GDPR Removal Request: " + runnerName + " — RunHub Bulgaria";
        String html = """
                <div style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; max-width: 520px; margin: 0 auto; padding: 24px; color: #171717;">
                  <div style="font-size: 18px; font-weight: 800; color: #FC4C02; margin-bottom: 12px;">RunHub Bulgaria</div>
                  <h2 style="margin: 0 0 8px; font-size: 20px;">New GDPR Removal Request</h2>
                  <p style="margin: 0 0 16px; font-size: 14px; color: #525252;">
                    A visitor submitted an Art. 17 / Art. 21 data removal request on RunHub:
                  </p>
                  <div style="background: #F5F6F8; border: 1px solid #E5E5E5; border-radius: 12px; padding: 14px 16px; font-size: 13px; line-height: 1.6;">
                    <div><strong>Runner profile:</strong> <a href="%s" style="color: #FC4C02; text-decoration: none;">%s</a></div>
                    <div><strong>Requester name:</strong> %s</div>
                    <div><strong>Contact email:</strong> %s</div>
                    <div><strong>Reason:</strong> %s</div>
                  </div>
                  <p style="margin: 18px 0; text-align: center;">
                    <a href="%s" style="display: inline-block; background: #FC4C02; color: #FFFFFF; text-decoration: none; font-weight: 700; font-size: 14px; padding: 11px 22px; border-radius: 10px;">
                      Review in GDPR Requests Tab
                    </a>
                  </p>
                </div>
                """.formatted(
                escapeHtml(profileUrl),
                escapeHtml(runnerName),
                escapeHtml(request.requesterName()),
                escapeHtml(request.requesterEmail()),
                escapeHtml(reason),
                escapeHtml(reviewUrl)
        );

        String text = "New GDPR Removal Request on RunHub Bulgaria\n\n"
                + "Runner profile: " + runnerName + " (" + profileUrl + ")\n"
                + "Requester name: " + request.requesterName() + "\n"
                + "Contact email: " + request.requesterEmail() + "\n"
                + "Reason: " + reason + "\n\n"
                + "Review in Organizer Studio -> GDPR Requests: " + reviewUrl;

        return send(toEmail, subject, html, text);
    }

    private boolean send(String toEmail, String subject, String html, String text) {
        if (!isConfigured()) {
            log.info("[Mail] No RESEND_API_KEY or BREVO_API_KEY configured; skipping outbound email to {}", toEmail);
            return false;
        }
        if (!resendApiKey.isEmpty()) {
            return sendViaResend(toEmail, subject, html, text);
        }
        return sendViaBrevo(toEmail, subject, html, text);
    }

    private boolean sendViaResend(String toEmail, String subject, String html, String text) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("from", fromEmail);
            body.put("to", List.of(toEmail));
            body.put("subject", subject);
            body.put("html", html);
            body.put("text", text);

            HttpRequest req = HttpRequest.newBuilder(URI.create(RESEND_API_URL))
                    .timeout(Duration.ofSeconds(12))
                    .header("Authorization", "Bearer " + resendApiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                    .build();

            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                log.info("[Mail] Sent email via Resend to {}", toEmail);
                return true;
            }
            log.warn("[Mail] Resend API returned {} for {}: {}", resp.statusCode(), toEmail, resp.body());
            return false;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception ex) {
            log.warn("[Mail] Resend email delivery failed for {}: {}", toEmail, ex.getMessage());
            return false;
        }
    }

    private boolean sendViaBrevo(String toEmail, String subject, String html, String text) {
        try {
            SenderParts sender = parseSender(fromEmail);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("sender", Map.of("name", sender.name(), "email", sender.email()));
            body.put("to", List.of(Map.of("email", toEmail)));
            body.put("subject", subject);
            body.put("htmlContent", html);
            body.put("textContent", text);

            HttpRequest req = HttpRequest.newBuilder(URI.create(BREVO_API_URL))
                    .timeout(Duration.ofSeconds(12))
                    .header("api-key", brevoApiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                    .build();

            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                log.info("[Mail] Sent email via Brevo to {}", toEmail);
                return true;
            }
            log.warn("[Mail] Brevo API returned {} for {}: {}", resp.statusCode(), toEmail, resp.body());
            return false;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception ex) {
            log.warn("[Mail] Brevo email delivery failed for {}: {}", toEmail, ex.getMessage());
            return false;
        }
    }

    private SenderParts parseSender(String raw) {
        int lt = raw.indexOf('<');
        int gt = raw.indexOf('>');
        if (lt >= 0 && gt > lt) {
            String name = raw.substring(0, lt).trim();
            String email = raw.substring(lt + 1, gt).trim();
            return new SenderParts(name.isEmpty() ? "RunHub Bulgaria" : name, email);
        }
        return new SenderParts("RunHub Bulgaria", raw.trim());
    }

    private String escapeHtml(String value) {
        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private record SenderParts(String name, String email) {
    }
}
