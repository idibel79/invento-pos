package ma.invento.pos.achat.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import ma.invento.pos.shared.domain.RegleMetierException;
import org.junit.jupiter.api.Test;

class BonDeCommandeTest {

    @Test
    void redige_l_objet_les_lignes_et_la_signature_de_la_boutique() {
        BonDeCommande bon = BonDeCommande.rediger(
                12,
                LocalDate.of(2026, 11, 30),
                "Sothema Distribution",
                "Karim",
                List.of(
                        new BonDeCommande.Ligne("DEMO-007", "Sirop contre la toux 125 ml", 28),
                        new BonDeCommande.Ligne("DEMO-3", "Smecta, 12 sachets", 1)),
                "Livraison avant vendredi",
                new BonDeCommande.Boutique("Boutique de démo", "Rabat", null, "contact@boutique.ma"));

        assertThat(bon.objet()).isEqualTo("Bon de commande n° 12 · Boutique de démo");
        assertThat(bon.texte())
                .startsWith("Bonjour Karim,")
                .contains("notre commande n° 12 du 30/11/2026 pour Sothema Distribution")
                .contains("DEMO-007      28  Sirop contre la toux 125 ml")
                .contains("DEMO-3         1  Smecta, 12 sachets")
                .contains("2 articles, 29 unités.")
                .contains("Note : Livraison avant vendredi")
                .endsWith("Boutique de démo\nRabat\ncontact@boutique.ma\n");
    }

    @Test
    void sans_contact_ni_nom_de_boutique() {
        BonDeCommande bon = BonDeCommande.rediger(
                1,
                LocalDate.of(2026, 1, 2),
                "Para Maroc",
                null,
                List.of(new BonDeCommande.Ligne("P1", "Crème", 1)),
                null,
                new BonDeCommande.Boutique(null, null, null, null));

        assertThat(bon.objet()).isEqualTo("Bon de commande n° 1 · Invento POS");
        assertThat(bon.texte())
                .startsWith("Bonjour,")
                .contains("1 article, 1 unité.")
                .doesNotContain("Note :");
    }

    @Test
    void fiche_fournisseur_nettoyee_et_email_verifie() {
        FicheFournisseur fiche = ReglesAchat.fiche("  Para   Maroc ", " 05 22 ", "", null, "  Rabat ", "   ");
        assertThat(fiche).isEqualTo(new FicheFournisseur("Para Maroc", "05 22", null, null, "Rabat", null));
        assertThatThrownBy(() -> ReglesAchat.fiche(" ", null, null, null, null, null))
                .isInstanceOf(RegleMetierException.class)
                .hasMessageContaining("obligatoire");
        assertThatThrownBy(() -> ReglesAchat.email("pas-un-email")).isInstanceOf(RegleMetierException.class);
        assertThatThrownBy(() -> ReglesAchat.verifierQuantite(0)).isInstanceOf(RegleMetierException.class);
    }
}
