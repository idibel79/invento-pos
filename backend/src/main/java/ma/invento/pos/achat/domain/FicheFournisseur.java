package ma.invento.pos.achat.domain;

/** Fiche d'un fournisseur nettoyée et validée ({@link ReglesAchat#fiche}). */
public record FicheFournisseur(
        String nom, String telephone, String email, String contact, String adresse, String note) {}
