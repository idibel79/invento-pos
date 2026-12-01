import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { z } from "zod";
import { messageErreur } from "../api/erreurs";
import { Dialogue } from "../ui/Dialogue";
import { telephone } from "../ui/format";
import {
  type Fournisseur,
  useEnregistrerFournisseur,
  useFournisseurs,
  useSupprimerFournisseur,
} from "./requetes";

type Popup =
  { type: "nouveau" } | { type: "modifier"; f: Fournisseur } | { type: "supprimer"; f: Fournisseur };

/** Achats › Fournisseurs : la liste des fournisseurs à qui passer les commandes (admin). */
export function Fournisseurs() {
  const fournisseurs = useFournisseurs(true);
  const [popup, setPopup] = useState<Popup | null>(null);
  const [desactives, setDesactives] = useState(false);
  const tous = fournisseurs.data ?? [];
  const liste = tous.filter((f) => f.actif !== desactives);
  const fermer = () => setPopup(null);

  return (
    <section className="admin-section clients-ecran">
      <div className="clients-tete">
        <h1 className="admin-titre">
          Fournisseurs{" "}
          <span className="texte-secondaire clients-resume">
            · {tous.filter((f) => f.actif).length} actifs
          </span>
        </h1>
        <div className="clients-filtres" role="group" aria-label="Filtre">
          <button
            type="button"
            className="pastille-filtre"
            aria-pressed={!desactives}
            onClick={() => setDesactives(false)}
          >
            Actifs
          </button>
          <button
            type="button"
            className="pastille-filtre"
            aria-pressed={desactives}
            onClick={() => setDesactives(true)}
          >
            Désactivés
          </button>
        </div>
        <button type="button" className="bouton bouton-plein" onClick={() => setPopup({ type: "nouveau" })}>
          + Nouveau fournisseur
        </button>
      </div>
      {fournisseurs.isError && (
        <p className="alerte alerte-danger" role="alert">
          {messageErreur(fournisseurs.error)}
        </p>
      )}
      <div className="clients-tableau fournisseurs-tableau" role="table" aria-label="Fournisseurs">
        <div className="clients-ligne clients-entete" role="row">
          <span role="columnheader">Nom</span>
          <span role="columnheader">Téléphone</span>
          <span role="columnheader">Email</span>
          <span role="columnheader" className="a-droite">
            Produits
          </span>
          <span role="columnheader">
            <span className="visuellement-cache">Actions</span>
          </span>
        </div>
        {fournisseurs.isPending && <p className="vide">Chargement…</p>}
        {fournisseurs.isSuccess && liste.length === 0 && (
          <p className="vide">
            {desactives ? "Aucun fournisseur désactivé." : "Aucun fournisseur. Ajoutez le premier."}
          </p>
        )}
        {liste.map((f) => (
          <div
            key={f.id}
            role="row"
            className={`clients-ligne cliquable${f.actif ? "" : " inactive"}`}
            title="Modifier le fournisseur"
            onClick={() => setPopup({ type: "modifier", f })}
          >
            <span role="cell" className="clients-nom">
              <span className="lien-nom">{f.nom}</span>
              {f.contact && <span className="texte-secondaire">· {f.contact}</span>}
            </span>
            <span role="cell" className="texte-secondaire">
              {f.telephone ? telephone(f.telephone) : "—"}
            </span>
            <span role="cell" className="texte-secondaire clients-note">
              {f.email ?? "Pas d'email"}
            </span>
            <span role="cell" className="a-droite chiffres">
              {f.produits}
            </span>
            <span role="cell" className="clients-actions">
              <button
                type="button"
                className="bouton bouton-contour bouton-petit"
                onClick={(e) => {
                  e.stopPropagation();
                  setPopup({ type: "modifier", f });
                }}
              >
                Modifier
              </button>
            </span>
          </div>
        ))}
      </div>
      {(popup?.type === "nouveau" || popup?.type === "modifier") && (
        <FournisseurDialogue
          fournisseur={popup.type === "modifier" ? popup.f : null}
          onFermer={fermer}
          onSupprimer={
            popup.type === "modifier" ? () => setPopup({ type: "supprimer", f: popup.f }) : undefined
          }
        />
      )}
      {popup?.type === "supprimer" && <SuppressionDialogue fournisseur={popup.f} onFermer={fermer} />}
    </section>
  );
}

// Règles indicatives pour guider la saisie ; le serveur reste seul juge.
const schema = z.object({
  nom: z.string().trim().min(1, "Obligatoire").max(120, "120 caractères maximum"),
  telephone: z.string().trim().max(30, "30 caractères maximum"),
  email: z.union([z.literal(""), z.email("Adresse email invalide").max(120, "120 caractères maximum")]),
  contact: z.string().trim().max(120, "120 caractères maximum"),
  adresse: z.string().trim().max(300, "300 caractères maximum"),
  note: z.string().trim().max(300, "300 caractères maximum"),
  actif: z.boolean(),
});
type Champs = z.infer<typeof schema>;

function ouAbsent(valeur: string): string | undefined {
  return valeur.trim() || undefined;
}

function FournisseurDialogue({
  fournisseur,
  onFermer,
  onSupprimer,
}: {
  fournisseur: Fournisseur | null;
  onFermer: () => void;
  onSupprimer?: () => void;
}) {
  const enregistrer = useEnregistrerFournisseur();
  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<Champs>({
    resolver: zodResolver(schema),
    defaultValues: {
      nom: fournisseur?.nom ?? "",
      telephone: fournisseur?.telephone ?? "",
      email: fournisseur?.email ?? "",
      contact: fournisseur?.contact ?? "",
      adresse: fournisseur?.adresse ?? "",
      note: fournisseur?.note ?? "",
      actif: fournisseur?.actif ?? true,
    },
  });

  const envoyer = handleSubmit((c) =>
    enregistrer.mutate(
      {
        id: fournisseur?.id ?? null,
        nom: c.nom,
        telephone: ouAbsent(c.telephone),
        email: ouAbsent(c.email),
        contact: ouAbsent(c.contact),
        adresse: ouAbsent(c.adresse),
        note: ouAbsent(c.note),
        actif: c.actif,
      },
      { onSuccess: onFermer },
    ),
  );

  const champ = (
    nom: Exclude<keyof Champs, "actif">,
    libelle: string,
    options: { placeholder?: string; inputMode?: "tel" | "email"; large?: boolean; autoFocus?: boolean } = {},
  ) => (
    <label className={`champ${options.large ? " champ-large" : ""}`}>
      <span className="libelle">{libelle}</span>
      <input
        autoFocus={options.autoFocus}
        placeholder={options.placeholder}
        inputMode={options.inputMode}
        autoComplete="off"
        {...register(nom)}
      />
      {errors[nom] && <span className="erreur-champ">{errors[nom].message}</span>}
    </label>
  );

  return (
    <Dialogue
      titre={fournisseur ? `Modifier ${fournisseur.nom}` : "Nouveau fournisseur"}
      onFermer={onFermer}
      largeur={600}
    >
      <form className="formulaire" onSubmit={envoyer} noValidate>
        <div className="grille-deux-colonnes">
          {champ("nom", "Nom", { placeholder: "Ex. Sothema Distribution", large: true, autoFocus: true })}
          {champ("email", "Email (facultatif)", {
            placeholder: "commandes@fournisseur.ma",
            inputMode: "email",
          })}
          {champ("telephone", "Téléphone (facultatif)", { placeholder: "05 22 00 00 00", inputMode: "tel" })}
          {champ("contact", "Personne à contacter (facultatif)")}
          {champ("adresse", "Adresse (facultatif)")}
          {champ("note", "Note (facultatif)", { placeholder: "Ex. livraison le mardi", large: true })}
        </div>
        <p className="texte-secondaire">
          Le bon de commande part à l'adresse email ; sans email, la commande est passée par téléphone et
          seulement enregistrée.
        </p>
        {fournisseur && (
          <label className="case">
            <input type="checkbox" {...register("actif")} />
            Actif (proposé pour les commandes)
          </label>
        )}
        {enregistrer.isError && (
          <p className="alerte alerte-danger" role="alert">
            {messageErreur(enregistrer.error)}
          </p>
        )}
        <div className="rangee-boutons">
          {onSupprimer && fournisseur?.actif && (
            <button type="button" className="bouton bouton-danger rangee-gauche" onClick={onSupprimer}>
              Supprimer
            </button>
          )}
          <button type="button" className="bouton bouton-contour" onClick={onFermer}>
            Annuler
          </button>
          <button type="submit" className="bouton bouton-plein" disabled={enregistrer.isPending}>
            {fournisseur ? "Enregistrer" : "Créer le fournisseur"}
          </button>
        </div>
      </form>
    </Dialogue>
  );
}

/** Suppression ; un fournisseur qui a déjà reçu une commande est seulement désactivé (le serveur décide). */
function SuppressionDialogue({ fournisseur, onFermer }: { fournisseur: Fournisseur; onFermer: () => void }) {
  const supprimer = useSupprimerFournisseur();
  const [desactive, setDesactive] = useState(false);

  if (desactive) {
    return (
      <Dialogue titre={`${fournisseur.nom} est désactivé`} onFermer={onFermer}>
        <div className="formulaire">
          <p>
            Des commandes ont déjà été passées à ce fournisseur : il a été désactivé au lieu d'être supprimé.
            Il n'est plus proposé pour les commandes ; ses commandes passées restent consultables.
          </p>
          <div className="rangee-boutons">
            <button type="button" className="bouton bouton-plein" onClick={onFermer}>
              Fermer
            </button>
          </div>
        </div>
      </Dialogue>
    );
  }

  return (
    <Dialogue titre={`Supprimer ${fournisseur.nom} ?`} onFermer={onFermer}>
      <div className="formulaire">
        <p>
          {`S'il n'a jamais reçu de commande, il est supprimé et retiré des fiches produits (${fournisseur.produits} produit${fournisseur.produits > 1 ? "s" : ""}). Sinon il est seulement désactivé.`}
        </p>
        {supprimer.isError && (
          <p className="alerte alerte-danger" role="alert">
            {messageErreur(supprimer.error)}
          </p>
        )}
        <div className="rangee-boutons">
          <button type="button" className="bouton bouton-contour" onClick={onFermer}>
            Annuler
          </button>
          <button
            type="button"
            className="bouton bouton-danger"
            disabled={supprimer.isPending}
            onClick={() =>
              supprimer.mutate(fournisseur.id, {
                onSuccess: ({ supprime }) => (supprime ? onFermer() : setDesactive(true)),
              })
            }
          >
            Supprimer
          </button>
        </div>
      </div>
    </Dialogue>
  );
}
