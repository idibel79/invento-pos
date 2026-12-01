package ma.invento.pos.achat.domain;

import java.util.regex.Pattern;
import ma.invento.pos.shared.domain.RegleMetierException;

/** Règles des fournisseurs et des commandes, sans dépendance technique. */
public final class ReglesAchat {

    public static final int NOM_MAX = 120;
    public static final int TELEPHONE_MAX = 30;
    public static final int EMAIL_MAX = 120;
    public static final int CONTACT_MAX = 120;
    public static final int ADRESSE_MAX = 300;
    public static final int NOTE_MAX = 300;
    public static final int QUANTITE_MAX = 100_000;
    public static final int LIGNES_MAX = 500;
    public static final int AUTRES_FOURNISSEURS_MAX = 20;
    public static final int ASSOCIATION_MAX = 20_000;

    private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");

    private ReglesAchat() {}

    /** Fiche nettoyée et validée ; seul le nom est obligatoire. */
    public static FicheFournisseur fiche(
            String nom, String telephone, String email, String contact, String adresse, String note) {
        String propre = nom == null ? "" : nom.strip().replaceAll("\\s+", " ");
        if (propre.isEmpty()) throw new RegleMetierException("Le nom du fournisseur est obligatoire.");
        if (propre.length() > NOM_MAX) {
            throw new RegleMetierException("Le nom ne peut pas dépasser " + NOM_MAX + " caractères.");
        }
        return new FicheFournisseur(
                propre,
                facultatif(telephone, TELEPHONE_MAX, "Le téléphone"),
                email(email),
                facultatif(contact, CONTACT_MAX, "Le contact"),
                facultatif(adresse, ADRESSE_MAX, "L'adresse"),
                facultatif(note, NOTE_MAX, "La note"));
    }

    /** Email facultatif, nettoyé et vérifié. */
    public static String email(String email) {
        String propre = facultatif(email, EMAIL_MAX, "L'email");
        if (propre != null && !EMAIL.matcher(propre).matches()) {
            throw new RegleMetierException("Adresse email invalide : " + propre);
        }
        return propre;
    }

    /** Texte facultatif : vide devient absent, trop long est refusé. */
    public static String facultatif(String texte, int max, String libelle) {
        if (texte == null || texte.isBlank()) return null;
        String propre = texte.strip();
        if (propre.length() > max) {
            throw new RegleMetierException(libelle + " ne peut pas dépasser " + max + " caractères.");
        }
        return propre;
    }

    public static void verifierQuantite(int quantite) {
        if (quantite < 1 || quantite > QUANTITE_MAX) {
            throw new RegleMetierException("Quantité invalide : entre 1 et " + QUANTITE_MAX + ".");
        }
    }
}
