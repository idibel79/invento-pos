import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, type Schemas } from "../api/client";
import { appel } from "../api/erreurs";

export type Fournisseur = Schemas["FournisseurDto"];
export type FournisseurProduit = Schemas["FournisseurProduitDto"];
export type ProduitAppro = Schemas["ProduitApproDto"];
export type ProduitACommander = Schemas["ProduitACommanderDto"];
export type Commande = Schemas["CommandeFournisseurDto"];

/** Fournisseurs, produits, liste « À commander » et commandes partagent ce préfixe : une opération les relit tous. */
const ACHATS = ["achats"] as const;

function useRelireAchats() {
  const queryClient = useQueryClient();
  return () => void queryClient.invalidateQueries({ queryKey: ACHATS });
}

/** Fournisseurs actifs (choix d'une commande) ; `inactifs` pour l'écran Paramètres. */
export function useFournisseurs(inactifs = false) {
  return useQuery({
    queryKey: [...ACHATS, "fournisseurs", inactifs],
    queryFn: () => appel(api.GET("/api/v1/fournisseurs", { params: { query: { inactifs } } })),
  });
}

export function useEnregistrerFournisseur() {
  const relire = useRelireAchats();
  return useMutation({
    mutationFn: ({ id, ...corps }: { id: number | null } & Schemas["FournisseurCommande"]) =>
      id === null
        ? appel(api.POST("/api/v1/fournisseurs", { body: corps }))
        : appel(api.PUT("/api/v1/fournisseurs/{id}", { params: { path: { id } }, body: corps })),
    onSuccess: relire,
  });
}

/** Supprime un fournisseur sans commande, sinon le désactive (réponse `supprime`). */
export function useSupprimerFournisseur() {
  const relire = useRelireAchats();
  return useMutation({
    mutationFn: (id: number) => appel(api.DELETE("/api/v1/fournisseurs/{id}", { params: { path: { id } } })),
    onSuccess: relire,
  });
}

/** Produits actifs avec leurs seuils et fournisseurs (admin), par pages. */
export function useProduitsAppro(recherche: string, page: number) {
  const texte = recherche.trim();
  return useQuery({
    queryKey: [...ACHATS, "produits", texte, page],
    queryFn: () =>
      appel(
        api.GET("/api/v1/approvisionnement/produits", {
          params: { query: { recherche: texte || undefined, page, taille: 50 } },
        }),
      ),
    placeholderData: keepPreviousData,
  });
}

export function useModifierApprovisionnement() {
  const relire = useRelireAchats();
  return useMutation({
    mutationFn: ({ id, ...corps }: { id: number } & Schemas["ApprovisionnementCommande"]) =>
      appel(api.PUT("/api/v1/approvisionnement/produits/{id}", { params: { path: { id } }, body: corps })),
    onSuccess: relire,
  });
}

export function useACommander() {
  return useQuery({
    queryKey: [...ACHATS, "a-commander"],
    queryFn: () => appel(api.GET("/api/v1/approvisionnement/a-commander")),
  });
}

/** Le serveur a-t-il un compte d'envoi d'email (SMTP) ? */
export function useEnvoiEmail() {
  return useQuery({
    queryKey: [...ACHATS, "envoi"],
    queryFn: () => appel(api.GET("/api/v1/approvisionnement/envoi")),
    staleTime: 5 * 60_000,
  });
}

export type StatutCommande = Commande["statut"];

/** Commandes d'un statut (toutes si absent) : toutes les en cours, les 300 closes les plus récentes. */
export function useCommandes(statut?: StatutCommande) {
  return useQuery({
    queryKey: [...ACHATS, "commandes", statut ?? "toutes"],
    queryFn: () => appel(api.GET("/api/v1/approvisionnement/commandes", { params: { query: { statut } } })),
  });
}

export function useEnvoyerCommande() {
  const relire = useRelireAchats();
  return useMutation({
    mutationFn: (corps: Schemas["NouvelleCommandeFournisseur"]) =>
      appel(api.POST("/api/v1/approvisionnement/commandes", { body: corps })),
    // Relu aussi en cas d'échec : un autre poste a pu commander les mêmes produits.
    onSettled: relire,
  });
}

export function useClore() {
  const relire = useRelireAchats();
  return useMutation({
    mutationFn: ({ id, statut }: { id: number; statut: "RECUE" | "ANNULEE" }) =>
      appel(
        api.POST("/api/v1/approvisionnement/commandes/{id}/cloture", {
          params: { path: { id } },
          body: { statut },
        }),
      ),
    onSettled: relire,
  });
}

/** Associe des produits à un fournisseur, qui devient leur principal (admin). */
export function useAssocier() {
  const relire = useRelireAchats();
  return useMutation({
    mutationFn: (corps: Schemas["AssociationFournisseur"]) =>
      appel(api.POST("/api/v1/approvisionnement/produits/fournisseur", { body: corps })),
    onSuccess: relire,
  });
}

/** Nombre de produits à commander, pour la notification de la barre de caisse (relu chaque minute). */
export function useNombreACommander() {
  return useQuery({
    queryKey: [...ACHATS, "a-commander", "nombre"],
    queryFn: () => appel(api.GET("/api/v1/approvisionnement/a-commander/nombre")),
    refetchInterval: 60_000,
  });
}
