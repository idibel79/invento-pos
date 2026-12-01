package ma.invento.pos.achat.infrastructure;

import jakarta.mail.internet.InternetAddress;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import ma.invento.pos.shared.domain.RegleMetierException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/**
 * Envoi des bons de commande par SMTP. Le compte d'envoi vient des variables d'environnement
 * {@code POS_SMTP_*} (voir .env.example) ; sans hôte, l'envoi est désactivé et l'écran le signale.
 */
@Component
public class EnvoiEmail {

    private static final Logger log = LoggerFactory.getLogger(EnvoiEmail.class);

    private final JavaMailSenderImpl expediteur;
    private final String adresse;

    EnvoiEmail(
            @Value("${pos.mail.hote:}") String hote,
            @Value("${pos.mail.port:587}") int port,
            @Value("${pos.mail.utilisateur:}") String utilisateur,
            @Value("${pos.mail.mot-de-passe:}") String motDePasse,
            @Value("${pos.mail.starttls:true}") boolean starttls,
            @Value("${pos.mail.expediteur:}") String adresse) {
        this.adresse = adresse.isBlank() ? utilisateur : adresse;
        if (hote.isBlank() || this.adresse.isBlank()) {
            this.expediteur = null;
            return;
        }
        JavaMailSenderImpl envoi = new JavaMailSenderImpl();
        envoi.setHost(hote);
        envoi.setPort(port);
        envoi.setDefaultEncoding(StandardCharsets.UTF_8.name());
        Properties proprietes = envoi.getJavaMailProperties();
        if (!utilisateur.isBlank()) {
            envoi.setUsername(utilisateur);
            envoi.setPassword(motDePasse);
            proprietes.put("mail.smtp.auth", "true");
        }
        proprietes.put("mail.smtp.starttls.enable", String.valueOf(starttls));
        proprietes.put("mail.smtp.connectiontimeout", "10000");
        proprietes.put("mail.smtp.timeout", "15000");
        proprietes.put("mail.smtp.writetimeout", "15000");
        this.expediteur = envoi;
    }

    public boolean estConfigure() {
        return expediteur != null;
    }

    /**
     * Envoie un email texte au nom de la boutique ; les réponses du fournisseur vont à {@code repondreA}
     * (email de la boutique) quand il est renseigné.
     */
    public void envoyer(String destinataire, String objet, String texte, String nomBoutique, String repondreA) {
        if (expediteur == null) {
            throw new RegleMetierException(
                    "L'envoi d'email n'est pas configuré sur le serveur : demandez à l'administrateur.");
        }
        try {
            var message = expediteur.createMimeMessage();
            var helper = new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
            helper.setFrom(new InternetAddress(adresse, nomBoutique, StandardCharsets.UTF_8.name()));
            helper.setTo(destinataire);
            if (repondreA != null && !repondreA.isBlank()) helper.setReplyTo(repondreA);
            helper.setSubject(objet);
            helper.setText(texte, false);
            expediteur.send(message);
        } catch (MailException | jakarta.mail.MessagingException | UnsupportedEncodingException e) {
            // Ni l'adresse ni le contenu dans le journal : seulement la nature de l'échec.
            log.warn("Envoi d'un bon de commande échoué : {}", e.getClass().getSimpleName());
            throw new RegleMetierException(
                    "L'email n'a pas pu être envoyé (serveur d'envoi injoignable ou adresse refusée). Réessayez.");
        }
    }
}
