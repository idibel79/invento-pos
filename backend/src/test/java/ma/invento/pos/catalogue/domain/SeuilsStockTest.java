package ma.invento.pos.catalogue.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SeuilsStockTest {

    @Test
    void seuils_absents_ou_coherents_sont_acceptes() {
        assertThat(SeuilsStock.erreur(null, null)).isEmpty();
        assertThat(SeuilsStock.erreur(5, null)).isEmpty();
        assertThat(SeuilsStock.erreur(null, 20)).isEmpty();
        assertThat(SeuilsStock.erreur(5, 5)).isEmpty();
        assertThat(SeuilsStock.erreur(5, 20)).isEmpty();
    }

    @Test
    void seuil_negatif_ou_max_sous_le_min_est_refuse() {
        assertThat(SeuilsStock.erreur(-1, null)).contains("Le stock min ne peut pas être négatif.");
        assertThat(SeuilsStock.erreur(null, -3)).contains("Le stock max ne peut pas être négatif.");
        assertThat(SeuilsStock.erreur(10, 4)).contains("Le stock max ne peut pas être inférieur au stock min.");
    }

    @Test
    void a_commander_quand_le_stock_atteint_le_stock_min() {
        assertThat(SeuilsStock.aCommander(5, 5)).isTrue();
        assertThat(SeuilsStock.aCommander(-2, 0)).isTrue();
        assertThat(SeuilsStock.aCommander(6, 5)).isFalse();
        assertThat(SeuilsStock.aCommander(0, null)).isFalse();
    }

    @Test
    void quantite_proposee_remonte_au_stock_max() {
        assertThat(SeuilsStock.quantiteProposee(3, 5, 20)).isEqualTo(17);
        // Stock négatif importé de Sobrus : la quantité couvre aussi le manque.
        assertThat(SeuilsStock.quantiteProposee(-2, 5, 20)).isEqualTo(22);
        // Sans stock max, on remonte au stock min, et toujours au moins 1.
        assertThat(SeuilsStock.quantiteProposee(2, 5, null)).isEqualTo(3);
        assertThat(SeuilsStock.quantiteProposee(5, 5, 5)).isEqualTo(1);
    }
}
