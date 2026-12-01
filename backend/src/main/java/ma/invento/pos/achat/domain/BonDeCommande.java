package ma.invento.pos.achat.domain;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Bon de commande envoyé au fournisseur par email : objet et texte brut, lisible dans toute messagerie. */
public record BonDeCommande(String objet, String texte) {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public record Ligne(String pid, String designation, int quantite) {}

    /** Coordonnées de la boutique en signature ; les valeurs absentes sont omises. */
    public record Boutique(String nom, String adresse, String telephone, String email) {}

    public static BonDeCommande rediger(
            long numero,
            LocalDate date,
            String fournisseur,
            String contact,
            List<Ligne> lignes,
            String note,
            Boutique boutique) {
        String nomBoutique = vide(boutique.nom()) ? "Invento POS" : boutique.nom();
        String objet = "Bon de commande n° " + numero + " · " + nomBoutique;

        int largeurPid = Math.max(
                4, lignes.stream().mapToInt(l -> l.pid().length()).max().orElse(0));
        StringBuilder texte = new StringBuilder();
        texte.append("Bonjour").append(vide(contact) ? "" : " " + contact).append(",\n\n");
        texte.append("Veuillez trouver ci-dessous notre commande n° ")
                .append(numero)
                .append(" du ")
                .append(DATE.format(date))
                .append(" pour ")
                .append(fournisseur)
                .append(".\n\n");
        texte.append(String.format("%-" + largeurPid + "s  %6s  %s%n", "Réf.", "Qté", "Désignation"));
        for (Ligne l : lignes) {
            texte.append(String.format("%-" + largeurPid + "s  %6d  %s%n", l.pid(), l.quantite(), l.designation()));
        }
        texte.append("\n")
                .append(lignes.size())
                .append(lignes.size() > 1 ? " articles" : " article")
                .append(", ");
        int total = lignes.stream().mapToInt(Ligne::quantite).sum();
        texte.append(total).append(total > 1 ? " unités.\n" : " unité.\n");
        if (!vide(note)) texte.append("\nNote : ").append(note).append("\n");
        texte.append("\nMerci de nous confirmer la disponibilité et le délai de livraison.\n\nCordialement,\n");
        texte.append(Stream.of(nomBoutique, boutique.adresse(), boutique.telephone(), boutique.email())
                .filter(Objects::nonNull)
                .filter(v -> !v.isBlank())
                .collect(Collectors.joining("\n")));
        texte.append("\n");
        return new BonDeCommande(objet, texte.toString());
    }

    private static boolean vide(String valeur) {
        return valeur == null || valeur.isBlank();
    }
}
