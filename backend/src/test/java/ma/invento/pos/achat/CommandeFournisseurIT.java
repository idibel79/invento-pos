package ma.invento.pos.achat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import ma.invento.pos.IntegrationTest;
import ma.invento.pos.catalogue.domain.Tva;
import ma.invento.pos.catalogue.infrastructure.TvaRepository;
import ma.invento.pos.identite.domain.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Fournisseurs, liste « À commander », envoi et clôture des commandes (sans compte SMTP en test). */
class CommandeFournisseurIT extends IntegrationTest {

    @Autowired
    TvaRepository tvas;

    private String admin;
    private String caissier;
    private String suffixe;

    @BeforeEach
    void preparer() throws Exception {
        admin = jetonAdmin();
        caissier = jeton(Role.CAISSIER);
        suffixe = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    @Test
    void un_produit_sous_son_stock_min_se_commande_une_seule_fois_jusqu_a_la_cloture() throws Exception {
        long fournisseur = creerFournisseur("Fournisseur " + suffixe, null);
        long produit = creerProduit();
        approvisionner(produit, 5, 20, fournisseur).andExpect(status().isOk());

        JsonNode ligne = aCommander(produit);
        assertThat(ligne).isNotNull();
        assertThat(ligne.get("quantiteProposee").asInt()).isEqualTo(20);
        assertThat(ligne.get("fournisseurs").get(0).get("principal").asBoolean())
                .isTrue();

        // Le caissier commande par téléphone (sans email) : le produit quitte la liste.
        JsonNode commande = lire(commander(caissier, fournisseur, false, produit, 12)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.statut").value("EN_COURS"))
                .andExpect(jsonPath("$.lignes[0].quantite").value(12))
                .andReturn());
        assertThat(aCommander(produit)).isNull();
        commander(admin, fournisseur, false, produit, 3).andExpect(status().isConflict());

        long id = commande.get("id").asLong();
        clore(caissier, id, "RECUE")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("RECUE"));
        clore(caissier, id, "ANNULEE").andExpect(status().isConflict());
        // Toujours sous son stock min (le stock arrive de l'inventaire Invento) : il revient.
        assertThat(aCommander(produit)).isNotNull();
    }

    @Test
    void l_envoi_par_email_est_refuse_sans_compte_smtp_et_ne_garde_pas_la_commande() throws Exception {
        long fournisseur = creerFournisseur("Fournisseur " + suffixe, "commandes@" + suffixe.toLowerCase() + ".ma");
        long produit = creerProduit();
        approvisionner(produit, 2, 10, fournisseur).andExpect(status().isOk());

        mvc.perform(get("/api/v1/approvisionnement/envoi").header(HttpHeaders.AUTHORIZATION, bearer(caissier)))
                .andExpect(jsonPath("$.emailConfigure").value(false));
        commander(caissier, fournisseur, true, produit, 4).andExpect(status().isUnprocessableEntity());
        assertThat(aCommander(produit)).isNotNull();
    }

    @Test
    void deux_postes_commandent_le_meme_produit_en_meme_temps_une_seule_commande_passe() throws Exception {
        long fournisseur = creerFournisseur("Fournisseur " + suffixe, null);
        long produit = creerProduit();
        approvisionner(produit, 1, 5, fournisseur).andExpect(status().isOk());

        List<CompletableFuture<Integer>> envois = new ArrayList<>();
        for (String jeton : List.of(admin, caissier, admin, caissier)) {
            envois.add(CompletableFuture.supplyAsync(() -> {
                try {
                    return commander(jeton, fournisseur, false, produit, 5)
                            .andReturn()
                            .getResponse()
                            .getStatus();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }));
        }
        List<Integer> statuts = envois.stream().map(CompletableFuture::join).toList();
        assertThat(statuts).containsOnly(201, 409).filteredOn(s -> s == 201).hasSize(1);
    }

    @Test
    void seuils_et_fournisseurs_reserves_a_l_admin_et_verifies() throws Exception {
        long fournisseur = creerFournisseur("Fournisseur " + suffixe, null);
        long autre = creerFournisseur("Autre " + suffixe, null);
        long produit = creerProduit();

        mvc.perform(post("/api/v1/fournisseurs")
                        .header(HttpHeaders.AUTHORIZATION, bearer(caissier))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("nom", "Interdit " + suffixe))))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/approvisionnement/produits/" + produit)
                        .header(HttpHeaders.AUTHORIZATION, bearer(caissier))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(appro(5, 20, fournisseur, List.of()))))
                .andExpect(status().isForbidden());
        approvisionner(produit, 10, 4, fournisseur).andExpect(status().isUnprocessableEntity());

        mvc.perform(put("/api/v1/approvisionnement/produits/" + produit)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(appro(5, 20, fournisseur, List.of(autre)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fournisseurs[0].id").value(fournisseur))
                .andExpect(jsonPath("$.fournisseurs[0].principal").value(true))
                .andExpect(jsonPath("$.fournisseurs[1].id").value(autre))
                .andExpect(jsonPath("$.fournisseurs[1].principal").value(false));
    }

    // ---------------------------------------------------------------- Outils

    private JsonNode aCommander(long produit) throws Exception {
        JsonNode liste = lire(mvc.perform(get("/api/v1/approvisionnement/a-commander")
                        .header(HttpHeaders.AUTHORIZATION, bearer(caissier)))
                .andExpect(status().isOk())
                .andReturn());
        for (JsonNode p : liste) {
            if (p.get("id").asLong() == produit) return p;
        }
        return null;
    }

    private ResultActions commander(String jeton, long fournisseur, boolean email, long produit, int quantite)
            throws Exception {
        Map<String, Object> corps = new HashMap<>();
        corps.put("fournisseurId", fournisseur);
        corps.put("email", email);
        corps.put("lignes", List.of(Map.of("produitId", produit, "quantite", quantite)));
        return mvc.perform(post("/api/v1/approvisionnement/commandes")
                .header(HttpHeaders.AUTHORIZATION, bearer(jeton))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(corps)));
    }

    private ResultActions clore(String jeton, long commande, String statut) throws Exception {
        return mvc.perform(post("/api/v1/approvisionnement/commandes/" + commande + "/cloture")
                .header(HttpHeaders.AUTHORIZATION, bearer(jeton))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("statut", statut))));
    }

    private ResultActions approvisionner(long produit, int min, int max, long fournisseur) throws Exception {
        return mvc.perform(put("/api/v1/approvisionnement/produits/" + produit)
                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(appro(min, max, fournisseur, List.of()))));
    }

    private static Map<String, Object> appro(int min, int max, long principal, List<Long> autres) {
        return Map.of(
                "stockMin", min, "stockMax", max, "fournisseurPrincipalId", principal, "autresFournisseurIds", autres);
    }

    private long creerFournisseur(String nom, String email) throws Exception {
        Map<String, Object> corps = new HashMap<>();
        corps.put("nom", nom);
        corps.put("email", email);
        return lire(mvc.perform(post("/api/v1/fournisseurs")
                                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json.writeValueAsString(corps)))
                        .andExpect(status().isCreated())
                        .andReturn())
                .get("id")
                .asLong();
    }

    /** Les TVA viennent de l'import (taux unique) ; on en crée une à 20 % si la base n'en a pas. */
    private long tvaAVingtPourCent() throws Exception {
        JsonNode liste = lire(mvc.perform(get("/api/v1/tvas").header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andReturn());
        for (JsonNode tva : liste) {
            if (tva.get("taux").decimalValue().compareTo(BigDecimal.valueOf(20)) == 0)
                return tva.get("id").asLong();
        }
        return tvas.save(new Tva("TVA 20 %", new BigDecimal("20.00"))).getId();
    }

    /** Produit neuf, stock 0. */
    private long creerProduit() throws Exception {
        Map<String, Object> commande = new HashMap<>();
        commande.put("pid", "A" + suffixe + UUID.randomUUID().toString().substring(0, 4));
        commande.put("designation", "ACHAT " + suffixe);
        commande.put("categorieId", reference("/api/v1/categories"));
        commande.put("zoneId", reference("/api/v1/zones"));
        commande.put("tvaId", tvaAVingtPourCent());
        commande.put("ppv", new BigDecimal("9.60"));
        commande.put("actif", true);
        commande.put("codesBarres", List.of());
        return lire(mvc.perform(post("/api/v1/produits")
                                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json.writeValueAsString(commande)))
                        .andExpect(status().isCreated())
                        .andReturn())
                .get("id")
                .asLong();
    }

    private long reference(String chemin) throws Exception {
        return lire(mvc.perform(post(chemin)
                                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json.writeValueAsString(Map.of(
                                        "nom",
                                        "Ref " + UUID.randomUUID().toString().substring(0, 8)))))
                        .andExpect(status().isCreated())
                        .andReturn())
                .get("id")
                .asLong();
    }
}
