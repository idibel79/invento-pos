package ma.invento.pos.catalogue.domain;

import java.util.Optional;

/**
 * Seuils de réapprovisionnement d'un produit : il est « à commander » quand son stock descend au stock
 * min, et la quantité proposée remonte le stock au stock max.
 */
public final class SeuilsStock {

    private SeuilsStock() {}

    /** Motif du refus des seuils saisis (fiche ou import), vide s'ils sont acceptables. */
    public static Optional<String> erreur(Integer stockMin, Integer stockMax) {
        if (stockMin != null && stockMin < 0) return Optional.of("Le stock min ne peut pas être négatif.");
        if (stockMax != null && stockMax < 0) return Optional.of("Le stock max ne peut pas être négatif.");
        if (stockMin != null && stockMax != null && stockMax < stockMin) {
            return Optional.of("Le stock max ne peut pas être inférieur au stock min.");
        }
        return Optional.empty();
    }

    /** À commander : un stock min est fixé et le stock est descendu à ce seuil ou en dessous. */
    public static boolean aCommander(int stock, Integer stockMin) {
        return stockMin != null && stock <= stockMin;
    }

    /**
     * Quantité proposée : de quoi remonter au stock max (au stock min s'il n'y a pas de max), au moins 1.
     */
    public static int quantiteProposee(int stock, int stockMin, Integer stockMax) {
        int cible = stockMax != null ? stockMax : stockMin;
        return Math.max(1, cible - stock);
    }
}
