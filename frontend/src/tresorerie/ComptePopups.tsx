import { useState } from "react";
import { messageErreur } from "../api/erreurs";
import { useUtilisateur } from "../auth/AuthContext";
import { arrondi, lireComptage } from "../caisse/cloture";
import { useParametres } from "../caisse/requetes";
import { Dialogue } from "../ui/Dialogue";
import { decimal, dh, lireMontant } from "../ui/format";
import { nouvelleCle, useMonCompte, useVerserALaPrincipale } from "./requetes";
import { VersementAValider } from "./VersementAValider";

/** Montant saisi avec son plafond ; signale un dépassement (le serveur refait la vérification et fait foi). */
function ChampPlafonne({
  id,
  libelle,
  plafond,
  saisie,
  onSaisie,
  autoFocus,
}: {
  id: string;
  libelle: string;
  plafond: number;
  saisie: string;
  onSaisie: (valeur: string) => void;
  autoFocus?: boolean;
}) {
  const montant = saisie.trim() === "" ? 0 : lireMontant(saisie);
  return (
    <>
      <label className="champ" htmlFor={id}>
        <span className="libelle">
          {libelle} · max <strong>{dh(plafond)}</strong>
        </span>
      </label>
      <div className="champ-montant">
        <input
          id={id}
          inputMode="decimal"
          autoComplete="off"
          placeholder={decimal(0)}
          value={saisie}
          onChange={(e) => onSaisie(e.target.value)}
          autoFocus={autoFocus}
        />
        <span>DH</span>
      </div>
      {montant !== null && montant > plafond && (
        <p className="erreur-champ">
          {libelle} : au plus {dh(plafond)}.
        </p>
      )}
    </>
  );
}

type Source = "CAISSE" | "COMPTE";

/**
 * Popup centrée : versement à la caisse principale, en espèces et en tickets TPE (comme le paiement d'un ticket).
 * Le caissier choisit d'abord d'où vient l'argent : le tiroir de sa caisse ouverte (ventes du jour comprises) ou
 * son compte (argent gardé sur lui), chaque mode dans son plafond. Un champ vide vaut 0.
 */
export function VerserDialogue({ onFermer }: { onFermer: () => void }) {
  const utilisateur = useUtilisateur();
  const compte = useMonCompte();
  const verser = useVerserALaPrincipale();
  const [choixSource, setChoixSource] = useState<Source | null>(null);
  const [especes, setEspeces] = useState("");
  const [tpe, setTpe] = useState("");
  const [cle] = useState(nouvelleCle);
  const enSession = compte.data?.sessionOuverte ?? false;
  // Sans caisse ouverte, seul le compte est possible : il est choisi d'office.
  const source: Source | null = !enSession ? "COMPTE" : choixSource;
  const saisie = lireComptage(especes, tpe);
  const plafonds =
    source === "CAISSE"
      ? { especes: compte.data?.plafondTiroirEspeces ?? 0, tpe: compte.data?.plafondTiroirTpe ?? 0 }
      : { especes: compte.data?.plafondCompteEspeces ?? 0, tpe: compte.data?.plafondCompteTpe ?? 0 };
  const montant = saisie === null ? 0 : arrondi(saisie.especes + saisie.tpe);
  const valide =
    source !== null &&
    saisie !== null &&
    montant > 0 &&
    saisie.especes <= plafonds.especes &&
    saisie.tpe <= plafonds.tpe;

  return (
    <Dialogue
      titre="Verser à la caisse principale"
      sousTitre={`Solde dû : ${dh(compte.data?.solde ?? 0)}`}
      onFermer={onFermer}
    >
      <fieldset className="a-valider-choix">
        <legend>Type de versement</legend>
        <div className="a-valider-options a-valider-options-2">
          {SOURCES.map((s) => {
            const impossible = s.valeur === "CAISSE" && !enSession;
            const classes = ["a-valider-option"];
            if (source === s.valeur) classes.push("choisie");
            if (impossible) classes.push("grisee");
            return (
              <label key={s.valeur} className={classes.join(" ")}>
                <span className="a-valider-option-titre">
                  <input
                    type="radio"
                    name="source-versement"
                    value={s.valeur}
                    checked={source === s.valeur}
                    disabled={impossible}
                    onChange={() => setChoixSource(s.valeur)}
                  />
                  {s.titre}
                </span>
                <span className="a-valider-option-aide">
                  {impossible ? "Caisse clôturée ou pas encore ouverte" : s.aide}
                </span>
              </label>
            );
          })}
        </div>
      </fieldset>
      {source !== null && (
        <>
          <ChampPlafonne
            id="versement-especes"
            libelle="Espèces"
            plafond={plafonds.especes}
            saisie={especes}
            onSaisie={setEspeces}
            autoFocus
          />
          <ChampPlafonne
            id="versement-tpe"
            libelle="Tickets TPE"
            plafond={plafonds.tpe}
            saisie={tpe}
            onSaisie={setTpe}
          />
        </>
      )}
      <p className="texte-secondaire">
        {utilisateur.role === "ADMIN"
          ? "Vous tenez la caisse principale : votre versement est auto-validé."
          : "Le versement reste en transit jusqu'à ce que l'admin confirme l'avoir reçu."}
      </p>
      {verser.isError && (
        <p className="alerte alerte-danger" role="alert">
          {messageErreur(verser.error)}
        </p>
      )}
      <div className="rangee-boutons">
        <button type="button" className="bouton bouton-contour" onClick={onFermer}>
          Annuler
        </button>
        <button
          type="button"
          className="bouton bouton-plein"
          disabled={!valide || verser.isPending}
          onClick={() => {
            if (saisie === null) return;
            const depuisTiroir = source === "CAISSE";
            verser.mutate(
              {
                montantEspeces: saisie.especes,
                montantTpe: saisie.tpe,
                tiroirEspeces: depuisTiroir ? saisie.especes : 0,
                tiroirTpe: depuisTiroir ? saisie.tpe : 0,
                cle,
              },
              { onSuccess: onFermer },
            );
          }}
        >
          Verser {montant > 0 ? dh(montant) : ""}
        </button>
      </div>
    </Dialogue>
  );
}

const SOURCES: { valeur: Source; titre: string; aide: string }[] = [
  { valeur: "CAISSE", titre: "Versement caisse", aide: "Depuis le tiroir (fond et ventes du jour compris)" },
  { valeur: "COMPTE", titre: "Versement compte", aide: "Depuis mon compte (argent gardé sur moi)" },
];

/** Popup centrée : versements reçus de la caisse principale, à confirmer ou refuser. */
export function AValiderDialogue({ onFermer }: { onFermer: () => void }) {
  const compte = useMonCompte();
  const fuseau = useParametres().data?.fuseauHoraire;
  const liste = compte.data?.aValider ?? [];

  return (
    <Dialogue titre="Versements à valider" onFermer={onFermer} largeur={520}>
      {compte.isError && (
        <p className="alerte alerte-danger" role="alert">
          {messageErreur(compte.error)}
        </p>
      )}
      {compte.isSuccess && liste.length === 0 ? (
        <p className="vide">Aucun versement à valider.</p>
      ) : (
        <ul className="liste-a-valider">
          {liste.map((v) => (
            <VersementAValider key={v.id} versement={v} emetteur="Caisse principale" fuseau={fuseau} />
          ))}
        </ul>
      )}
      <div className="rangee-boutons">
        <button type="button" className="bouton bouton-contour" onClick={onFermer}>
          Fermer
        </button>
      </div>
    </Dialogue>
  );
}
