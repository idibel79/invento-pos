import { zodResolver } from "@hookform/resolvers/zod";
import { useForm, useWatch } from "react-hook-form";
import { z } from "zod";
import { messageErreur } from "../api/erreurs";
import { Dialogue } from "../ui/Dialogue";
import { type FournisseurProduit, useFournisseurs, useModifierApprovisionnement } from "./requetes";

/** Ce que la fiche d'approvisionnement montre d'un produit (écran Produits ou liste À commander). */
export interface ProduitAApprovisionner {
  id: number;
  pid: string;
  designation: string;
  stock: number;
  stockMin?: number | null;
  stockMax?: number | null;
  fournisseurs: FournisseurProduit[];
}

const seuil = z
  .string()
  .trim()
  .refine((v) => v === "" || /^\d{1,6}$/.test(v), "Nombre entier positif");

// Règles indicatives pour guider la saisie ; le serveur reste seul juge.
const schema = z
  .object({
    stockMin: seuil,
    stockMax: seuil,
    principal: z.string(),
    autres: z.array(z.number()),
  })
  .refine((c) => c.stockMin === "" || c.stockMax === "" || Number(c.stockMax) >= Number(c.stockMin), {
    path: ["stockMax"],
    message: "Le stock max ne peut pas être inférieur au stock min",
  });
type Champs = z.infer<typeof schema>;

/**
 * Fiche d'approvisionnement d'un produit (admin) : stock min et max, fournisseur principal choisi
 * d'office pour la commande, et d'autres fournisseurs proposables au moment de commander.
 */
export function ApprovisionnementDialogue({
  produit,
  onFermer,
}: {
  produit: ProduitAApprovisionner;
  onFermer: () => void;
}) {
  const fournisseurs = useFournisseurs();
  const modifier = useModifierApprovisionnement();
  const principalActuel = produit.fournisseurs.find((f) => f.principal) ?? produit.fournisseurs[0];
  const {
    register,
    handleSubmit,
    control,
    setValue,
    formState: { errors },
  } = useForm<Champs>({
    resolver: zodResolver(schema),
    defaultValues: {
      stockMin: produit.stockMin != null ? String(produit.stockMin) : "",
      stockMax: produit.stockMax != null ? String(produit.stockMax) : "",
      principal: principalActuel ? String(principalActuel.id) : "",
      autres: produit.fournisseurs.filter((f) => f.id !== principalActuel?.id).map((f) => f.id),
    },
  });
  const principal = useWatch({ control, name: "principal" });
  const autres = useWatch({ control, name: "autres" });
  const actifs = fournisseurs.data ?? [];

  const envoyer = handleSubmit((c) => {
    const principalId = c.principal ? Number(c.principal) : null;
    modifier.mutate(
      {
        id: produit.id,
        stockMin: c.stockMin === "" ? undefined : Number(c.stockMin),
        stockMax: c.stockMax === "" ? undefined : Number(c.stockMax),
        fournisseurPrincipalId: principalId ?? undefined,
        autresFournisseurIds: principalId === null ? [] : c.autres.filter((id) => id !== principalId),
      },
      { onSuccess: onFermer },
    );
  });

  const basculer = (id: number) =>
    setValue("autres", autres.includes(id) ? autres.filter((a) => a !== id) : [...autres, id], {
      shouldDirty: true,
    });

  return (
    <Dialogue
      titre={produit.designation}
      sousTitre={`${produit.pid} · stock actuel ${produit.stock}`}
      onFermer={onFermer}
      largeur={520}
    >
      <form className="formulaire" onSubmit={envoyer} noValidate>
        <div className="grille-deux-colonnes">
          <label className="champ">
            <span className="libelle">Stock min</span>
            <input inputMode="numeric" placeholder="Non suivi" autoFocus {...register("stockMin")} />
            {errors.stockMin && <span className="erreur-champ">{errors.stockMin.message}</span>}
          </label>
          <label className="champ">
            <span className="libelle">Stock max</span>
            <input inputMode="numeric" placeholder="—" {...register("stockMax")} />
            {errors.stockMax && <span className="erreur-champ">{errors.stockMax.message}</span>}
          </label>
        </div>
        <p className="texte-secondaire">
          À commander quand le stock descend au stock min ; la quantité proposée remonte au stock max.
        </p>
        <label className="champ">
          <span className="libelle">Fournisseur principal</span>
          <select {...register("principal")}>
            <option value="">Aucun</option>
            {actifs.map((f) => (
              <option key={f.id} value={f.id}>
                {f.nom}
              </option>
            ))}
          </select>
          <span className="texte-secondaire">Choisi d'office pour la commande.</span>
        </label>
        {principal && actifs.length > 1 && (
          <fieldset className="champ appro-autres">
            <legend className="libelle">Autres fournisseurs (facultatif)</legend>
            {actifs
              .filter((f) => String(f.id) !== principal)
              .map((f) => (
                <label key={f.id} className="case">
                  <input type="checkbox" checked={autres.includes(f.id)} onChange={() => basculer(f.id)} />
                  {f.nom}
                </label>
              ))}
            <span className="texte-secondaire">Proposés à la place du principal au moment de commander.</span>
          </fieldset>
        )}
        {fournisseurs.isSuccess && actifs.length === 0 && (
          <p className="texte-secondaire">Aucun fournisseur : ajoutez-les dans Achats › Fournisseurs.</p>
        )}
        {modifier.isError && (
          <p className="alerte alerte-danger" role="alert">
            {messageErreur(modifier.error)}
          </p>
        )}
        <div className="rangee-boutons">
          <button type="button" className="bouton bouton-contour" onClick={onFermer}>
            Annuler
          </button>
          <button type="submit" className="bouton bouton-plein" disabled={modifier.isPending}>
            Enregistrer
          </button>
        </div>
      </form>
    </Dialogue>
  );
}
