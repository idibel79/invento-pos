package ma.invento.pos.achat.domain;

/** Commande fournisseur : en cours jusqu'à sa clôture, marchandise reçue ou non. */
public enum StatutCommande {
    EN_COURS,
    RECUE,
    ANNULEE
}
