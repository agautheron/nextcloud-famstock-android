#!/usr/bin/env python3
"""Generates app/src/main/res/values{,-fr}/strings.xml from one table.

Edit STRINGS / PLURALS below, then run:  python3 tools/strings.py
`--check` (CI) fails if the XML files are out of date or a key used in the
Kotlin code is missing.
"""
import re
import sys
from pathlib import Path
from xml.sax.saxutils import escape

ROOT = Path(__file__).resolve().parents[1]

# key: (English, French)
STRINGS = {
    "app_name": ("Nextcloud Stock", "Nextcloud Stock"),
    "inventory_title": ("Family inventory", "Inventaire familial"),
    "accounts": ("Accounts", "Comptes"),
    "add_account": ("Add a Nextcloud account", "Ajouter un compte Nextcloud"),
    "logout": ("Log out", "Se déconnecter"),
    "logout_title": ("Log out?", "Se déconnecter ?"),
    "logout_text": ("%1$s on %2$s will be removed from this device, with its offline copy and any changes not sent yet.",
                    "%1$s sur %2$s sera retiré de cet appareil, avec sa copie hors ligne et les modifications pas encore envoyées."),
    "back": ("Back", "Retour"),
    "cancel": ("Cancel", "Annuler"),
    "close": ("Close", "Fermer"),
    "ok": ("OK", "OK"),
    "save": ("Save", "Enregistrer"),
    "delete": ("Delete", "Supprimer"),
    "dismiss": ("Dismiss", "Masquer"),
    "review": ("Review", "Voir"),
    "share": ("Share", "Partager"),
    "print": ("Print", "Imprimer"),
    "all": ("All", "Tout"),
    "everyone": ("Everyone", "Tout le monde"),
    "search": ("Search…", "Rechercher…"),
    "add_item": ("Add an item", "Ajouter un article"),
    "new_item": ("New item", "Nouvel article"),
    "empty_inventory": ("Nothing here yet. Tap + to add the first item.", "Rien pour l'instant. Touchez + pour ajouter le premier article."),
    "no_match": ("No item matches.", "Aucun article ne correspond."),
    "sync_now": ("Sync now", "Synchroniser"),
    "last_sync": ("Last sync: %1$s", "Dernière synchro : %1$s"),
    "not_synced": ("Not sent to the server yet", "Pas encore envoyé au serveur"),
    "status_offline": ("Offline. Your changes are kept on this device and will be sent automatically.",
                       "Hors ligne. Vos modifications sont gardées sur l'appareil et seront envoyées automatiquement."),
    "status_auth": ("The server refused the login. Log in again.", "Le serveur a refusé la connexion. Reconnectez-vous."),
    "status_access": ("Your account is not allowed to use Stock on this server.", "Votre compte n'a pas accès à Stock sur ce serveur."),
    "status_server": ("Sync error: %1$s", "Erreur de synchronisation : %1$s"),
    "login_again": ("Log in", "Se connecter"),
    "problem_deleted": ("“%1$s” was deleted on the server; your changes to it were dropped.",
                        "« %1$s » a été supprimé sur le serveur ; vos modifications ont été abandonnées."),
    "problem_refused": ("“%1$s” was refused by the server: %2$s", "« %1$s » a été refusé par le serveur : %2$s"),
    "conflict_short": ("Changed elsewhere", "Modifié ailleurs"),
    "conflict_title": ("Changed on another device", "Modifié sur un autre appareil"),
    "conflict_text": ("Someone changed this item while you were editing it. Below: your version → the version on the server (shown).",
                      "Quelqu'un a modifié cet article pendant que vous le modifiiez. Ci-dessous : votre version → la version du serveur (affichée)."),
    "conflict_deleted": ("You deleted this item, but someone changed it meanwhile.", "Vous avez supprimé cet article, mais quelqu'un l'a modifié entre-temps."),
    "conflict_row": ("%1$s: %2$s → %3$s", "%1$s : %2$s → %3$s"),
    "conflict_keep_mine": ("Keep mine", "Garder la mienne"),
    "conflict_keep_theirs": ("Keep theirs", "Garder celle du serveur"),
    "conflict_delete_anyway": ("Delete anyway", "Supprimer quand même"),
    "item_gone": ("This item no longer exists.", "Cet article n'existe plus."),
    "field_category": ("Category", "Catégorie"),
    "field_name": ("Name / model", "Nom / modèle"),
    "field_brand": ("Brand", "Marque"),
    "field_owner": ("Owner", "Propriétaire"),
    "field_size": ("Size", "Taille"),
    "field_quantity": ("Quantity", "Quantité"),
    "field_location": ("Location", "Emplacement"),
    "field_state": ("Condition", "État"),
    "field_purchase_date": ("Purchase date", "Date d'achat"),
    "field_price": ("Price", "Prix"),
    "field_notes": ("Notes", "Notes"),
    "error_name": ("The name is required.", "Le nom est obligatoire."),
    "pick_date": ("Pick a date", "Choisir une date"),
    "less": ("Less", "Moins"),
    "more": ("More", "Plus"),
    "created_by": ("Added by %1$s", "Ajouté par %1$s"),
    "state_new": ("New", "Neuf"),
    "state_good": ("Good", "Bon état"),
    "state_used": ("Used", "Usé"),
    "state_worn": ("Worn out", "Très usé"),
    "state_to_give": ("To give / sell", "À donner / vendre"),
    "take_photo": ("Camera", "Appareil photo"),
    "choose_photo": ("Gallery", "Galerie"),
    "remove_photo": ("Remove the picture", "Retirer la photo"),
    "photo_unreadable": ("This picture could not be read.", "Impossible de lire cette image."),
    "delete_title": ("Delete this item?", "Supprimer cet article ?"),
    "delete_text": ("“%1$s” will be deleted for the whole family.", "« %1$s » sera supprimé pour toute la famille."),
    "qr_label": ("QR label", "Étiquette QR"),
    "qr_after_sync": ("The label will be available once the item is sent to the server.",
                      "L'étiquette sera disponible quand l'article aura été envoyé au serveur."),
    "scan_label": ("Scan a label", "Scanner une étiquette"),
    "scan_prompt": ("Scan a Stock label", "Scannez une étiquette Stock"),
    "qr_not_famstock": ("This QR code is not a Stock label.", "Ce QR code n'est pas une étiquette Stock."),
    "qr_unknown_server": ("This label belongs to %1$s: add that account first.", "Cette étiquette appartient à %1$s : ajoutez d'abord ce compte."),
    "qr_item_not_found": ("This item is not in the inventory (deleted?).", "Cet article n'est pas dans l'inventaire (supprimé ?)."),
    "server_address": ("Server address", "Adresse du serveur"),
    "login_intro": ("Log in to your Nextcloud. The family inventory stays available offline; changes are sent when the network is back.",
                    "Connectez-vous à votre Nextcloud. L'inventaire familial reste consultable hors ligne ; les modifications sont envoyées au retour du réseau."),
    "login_button": ("Log in", "Se connecter"),
    "login_connecting": ("Connecting…", "Connexion…"),
    "login_waiting": ("Grant access in the browser, then come back here.", "Autorisez l'accès dans le navigateur, puis revenez ici."),
    "login_open_browser": ("Open the browser again", "Rouvrir le navigateur"),
    "login_http_warning": ("Without https, your password and data travel unencrypted. Only use this on your home network.",
                           "Sans https, le mot de passe et les données circulent en clair. À réserver au réseau de la maison."),
    "login_requirements": ("The Stock app must be installed on the Nextcloud server (Apps → Organization).",
                           "L'application Stock doit être installée sur le serveur Nextcloud (Applications → Organisation)."),
    "login_unreachable": ("The server cannot be reached. Check the address and the network.", "Serveur injoignable. Vérifiez l'adresse et le réseau."),
    "login_not_nextcloud": ("No Nextcloud server was found at this address.", "Aucun serveur Nextcloud trouvé à cette adresse."),
    "login_app_missing": ("Stock is not installed on this server. Ask the administrator to install it.",
                          "Stock n'est pas installé sur ce serveur. Demandez à l'administrateur de l'installer."),
    "login_no_access": ("Your account is not allowed to use Stock on this server.", "Votre compte n'a pas accès à Stock sur ce serveur."),
    "login_timeout": ("The login took too long. Try again.", "La connexion a pris trop de temps. Réessayez."),
    # ---- categories created from the app (1.2)
    "category_new": ("New category", "Nouvelle catégorie"),
    "category_name": ("Name *", "Nom *"),
    "category_icon": ("Icon", "Icône"),
    "category_size_label": ("Size label", "Libellé de la taille"),
    "category_size_label_hint": ("e.g. EU size", "ex. Pointure (EU)"),
    "category_size_hint": ("Size example", "Exemple de taille"),
    "category_fields": ("Other information to record", "Autres informations à enregistrer"),
    "category_admin_only": ("Only administrators can change a category once it is created.",
                            "Une fois créée, seuls les administrateurs peuvent modifier la catégorie."),
    "category_created": ("Category “%1$s” created", "Catégorie « %1$s » créée"),
    "category_refused": ("The category was not created: %1$s", "La catégorie n'a pas été créée : %1$s"),
    "category_offline": ("Creating a category needs a connection to the server.",
                         "Créer une catégorie nécessite une connexion au serveur."),
    "category_edit": ("Edit the lists and fields", "Modifier les listes et les champs"),
    "category_edit_title": ("Lists and fields: %1$s", "Listes et champs : %1$s"),
    "category_edit_help": ("Items keep the values already entered, even if you remove a choice or a field.",
                           "Les articles gardent les valeurs déjà saisies, même si vous retirez un choix ou un champ."),
    "category_saved": ("Category “%1$s” updated", "Catégorie « %1$s » modifiée"),
    "category_not_changed": ("The category was not changed: %1$s", "La catégorie n'a pas été modifiée : %1$s"),
    "category_edit_offline": ("Changing a category needs a connection to the server.",
                              "Modifier une catégorie nécessite une connexion au serveur."),
    "create": ("Create", "Créer"),
    "remove": ("Remove", "Retirer"),
    "clear": ("Clear", "Effacer"),
    "field_label": ("Field name", "Nom du champ"),
    "field_type": ("Type", "Type"),
    "field_add": ("Add a field", "Ajouter un champ"),
    "field_text": ("Text", "Texte"),
    "field_number": ("Number", "Nombre"),
    "field_date": ("Date", "Date"),
    "field_bool": ("Yes / no", "Oui / non"),
    "field_choice": ("List of choices", "Liste de choix"),
    "field_options": ("Choices, separated by commas", "Choix, séparés par des virgules"),
    "error_options": ("Give at least one choice.", "Indiquez au moins un choix."),
    "sort_by": ("Sort: %1$s", "Tri : %1$s"),
    "sort_name": ("Name", "Nom"),
    "sort_updated": ("Last modified", "Dernière modification"),
    "sort_ascending": ("Ascending", "Croissant"),
    "sort_descending": ("Descending", "Décroissant"),
    "view_cards": ("Cards", "Cartes"),
    "view_list": ("List", "Liste"),
    "choice_all": ("%1$s: all", "%1$s : tout"),
    "error_name_required": ("Enter a name.", "Saisissez un nom."),
    "error_number": ("A number is expected.", "Un nombre est attendu."),
    "error_date": ("Invalid date (YYYY-MM-DD).", "Date invalide (AAAA-MM-JJ)."),
    "error_too_long": ("Too long.", "Trop long."),
    "error_due_before_start": ("The return date must be after the loan date.", "La date de retour doit être après la date du prêt."),
    # ---- loans (1.2)
    "loans": ("Loans", "Prêts"),
    "loans_all": ("All items", "Tous les articles"),
    "loans_lent": ("Lent", "Prêtés"),
    "loans_borrowed": ("Borrowed", "Empruntés"),
    "loans_overdue": ("Overdue", "En retard"),
    "loans_overdue_count": ("Overdue (%1$d)", "En retard (%1$d)"),
    "loans_given_back": ("Given back", "Rendus"),
    "loan_lend": ("Lend…", "Prêter…"),
    "loan_borrow": ("This item is borrowed…", "Cet objet est emprunté…"),
    "loan_to": ("Lent to *", "Prêté à *"),
    "loan_from": ("Borrowed from *", "Emprunté à *"),
    "loan_contact": ("Contact (optional)", "Contact (facultatif)"),
    "loan_start": ("Since", "Depuis le"),
    "loan_due": ("To be returned on", "À rendre le"),
    "loan_new_due": ("New return date", "Nouvelle date de retour"),
    "loan_lent_to": ("Lent to %1$s", "Prêté à %1$s"),
    "loan_borrowed_from": ("Borrowed from %1$s", "Emprunté à %1$s"),
    "loan_given_back_to": ("Given back to %1$s", "Rendu à %1$s"),
    "loan_since": ("Since %1$s", "Depuis le %1$s"),
    "loan_until": ("until %1$s", "jusqu'au %1$s"),
    "loan_overdue_since": ("overdue since %1$s", "en retard depuis le %1$s"),
    "loan_came_back": ("It came back", "Il est revenu"),
    "loan_gave_back": ("I gave it back", "Je l'ai rendu"),
    "loan_history": ("History (%1$d)", "Historique (%1$d)"),
    "notif_channel": ("Overdue loans", "Prêts en retard"),
    "notif_channel_text": ("Reminders when a lent or borrowed item should have been returned.",
                           "Rappels quand un objet prêté ou emprunté aurait dû être rendu."),
    "notif_title": ("Loan overdue", "Prêt en retard"),
    "notif_lent": ("“%1$s” lent to %2$s should have been returned on %3$s.",
                   "« %1$s », prêté à %2$s, devait être rendu le %3$s."),
    "notif_borrowed": ("Give “%1$s” back to %2$s: it was due on %3$s.",
                       "Rendez « %1$s » à %2$s : c'était prévu le %3$s."),
}

# key: ({quantity: English}, {quantity: French})
PLURALS = {
    "pending_changes": (
        {"one": "%1$d change waiting to be sent", "other": "%1$d changes waiting to be sent"},
        {"one": "%1$d modification en attente d'envoi", "many": "%1$d modifications en attente d'envoi", "other": "%1$d modifications en attente d'envoi"},
    ),
    "conflicts": (
        {"one": "%1$d item was changed elsewhere meanwhile", "other": "%1$d items were changed elsewhere meanwhile"},
        {"one": "%1$d article a été modifié ailleurs entre-temps", "many": "%1$d articles ont été modifiés ailleurs entre-temps", "other": "%1$d articles ont été modifiés ailleurs entre-temps"},
    ),
}


def android_escape(text: str) -> str:
    text = escape(text)
    return text.replace("\\", "\\\\").replace("'", "\\'").replace('"', '\\"').replace("\n", "\\n")


def render(lang: int) -> str:
    lines = ['<?xml version="1.0" encoding="utf-8"?>',
             "<!-- Generated by tools/strings.py: edit the table there, not this file. -->",
             "<resources>"]
    for key, values in STRINGS.items():
        extra = ' translatable="false"' if key == "app_name" and lang == 0 else ""
        if key == "app_name" and lang == 1:
            continue
        lines.append(f'    <string name="{key}"{extra}>{android_escape(values[lang])}</string>')
    for key, forms in PLURALS.items():
        lines.append(f'    <plurals name="{key}">')
        for quantity, text in forms[lang].items():
            lines.append(f'        <item quantity="{quantity}">{android_escape(text)}</item>')
        lines.append("    </plurals>")
    lines.append("</resources>")
    return "\n".join(lines) + "\n"


def main() -> int:
    check = "--check" in sys.argv
    used = set(re.findall(r"R\.(?:string|plurals)\.([a-z0-9_]+)",
                          "".join(p.read_text() for p in (ROOT / "app/src/main").rglob("*.kt"))))
    used |= set(re.findall(r"@string/([a-z0-9_]+)", "".join(p.read_text() for p in (ROOT / "app/src/main").rglob("*.xml"))))
    missing = sorted(used - set(STRINGS) - set(PLURALS))
    unused = sorted(set(STRINGS) - used - {"app_name"})
    if missing:
        print("missing strings:", ", ".join(missing))
    if unused:
        print("unused strings:", ", ".join(unused))
    status = 1 if missing else 0
    for lang, folder in ((0, "values"), (1, "values-fr")):
        path = ROOT / "app/src/main/res" / folder / "strings.xml"
        content = render(lang)
        if check:
            if not path.exists() or path.read_text() != content:
                print(f"{path.relative_to(ROOT)} is out of date: run python3 tools/strings.py")
                status = 1
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content)
    if status == 0:
        print(f"strings OK: {len(STRINGS)} strings, {len(PLURALS)} plurals, en + fr")
    return status


if __name__ == "__main__":
    sys.exit(main())
