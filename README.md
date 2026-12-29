<div align="center">
  <a href="https://eblcraft.it/">
    <img src="https://raw.githubusercontent.com/EBLPlugins/.github/main/profile/assets/banner.svg" width="100%" alt="EBLPlugins — PlayerWarps">
  </a>

  <br><br>

  <h1>✦ PlayerWarps — EBLCraft Edition</h1>
  <p>
    <strong>Hub unificato per Warp del Server (EssentialsX), Player Warps e Slot Sponsorizzati in BlazeCoins per EBLCraft.</strong><br>
    Localizzato in italiano, integrato con <strong>LuckPerms</strong>, <strong>BlazeCommons3</strong> e aggiornato a <strong>Paper 26.3</strong> &amp; <strong>Java 25</strong>.
  </p>

  <p>
    <img src="https://img.shields.io/badge/Paper-26.3-4FD1FF?style=flat-square" alt="Paper 26.3">
    <img src="https://img.shields.io/badge/Java-25-F5A347?style=flat-square" alt="Java 25">
    <img src="https://img.shields.io/badge/Versione-2.0.0-4ADE80?style=flat-square" alt="Versione 2.0.0">
    <img src="https://img.shields.io/badge/EBLCraft-Network-C084FC?style=flat-square" alt="EBLCraft Network">
  </p>
</div>

---

## ✨ Panoramica e novità del fork

Questa è la fork ufficiale mantenuta da **EBLPlugins** basata su [`onlyarial/Player-Warps`](https://github.com/onlyarial/Player-Warps), completamente riprogettata per il network **EBLCraft**:

- **Warp del Server come schermata iniziale** — `/pwarp` apre subito i **Warp del Server (EssentialsX)** filtrati in base ai permessi; l'header in alto permette di passare istantaneamente alla scheda secondaria **Player Warps** (ordinati di default per **Più visitati**).
- **Slot Sponsorizzati a tempo in BlazeCoins (`BlazeCommons3`)** — Una fascia condivisa da **7 slot** (affiancata da pannelli arancioni) appare sia nell'ultima riga di **Warp del Server** (`37–43`, pannelli `36, 44`) sia nella prima riga di **Player Warps** (`10–16`, pannelli `9, 17`). I giocatori possono sponsorizzare un proprio Player Warp per una durata configurabile (default `7 giorni` / `250 BlazeCoins`), con **doppia conferma di sicurezza** (pulsanti invertiti tra Passo 1 e Passo 2), transazioni asincrone, rimborso automatico in caso di race condition e toggle rapidi (`sponsored.enabled`, `show-in-server-menu`, `show-in-players-menu`).
- **Sistema Rank EBLCraft completamente configurabile** — Tutti possono visitare i warp permessi, usare preferiti e ordinare; la creazione e la gestione dei Player Warps sono riservate ai rank configurabili in `config.yml` (di default **Diamante** e **Netherite**, rilevati via **LuckPerms**, fallback **Vault** o permessi diretti).
- **Supporto nativo Paper 26.3 &amp; Java 25** — API Adventure 5.2 / MiniMessage senza `ChatColor` deprecati, `PlayerProfile` asincroni per teste custom e Gradle 9.9.4.
- **Sicurezza e Performance** — Verifica permessi sia in click GUI sia prima di `teleportAsync`, protezione anti-trappola (`SafeLocation`), sanitizzazione dei tag Adventure (`<click>`, `<hover>`, `<obf>`), protezione contro il consumo di item custom nei costi opzionali, salvataggi YAML asincroni con purge automatico delle sponsorizzazioni scadute ogni 60s.

---

## ⭐ Slot Sponsorizzati (BlazeCommons3 / BlazeCoins)

Gli slot sponsorizzati offrono visibilità immediata sia nella schermata iniziale di `/pwarp` sia in cima al menu **Player Warps**, senza introdurre vantaggi Pay-to-Win:

- **Posizione e capienza**: fascia condivisa da **7 slot** con **pannelli arancioni laterali**:
  - **Warp del Server** (`guis/server_warps_menu.yml`): ultima riga (`37–43`), pannelli arancioni a `36` e `44` (espandibile a 14 slot spostando `28..34` da `warp-slots` a `sponsored.slots`).
  - **Player Warps** (`guis/main_menu.yml`): prima riga (`10–16`), pannelli arancioni a `9` e `17` (i warp già mostrati nella fascia sponsorizzata non vengono duplicati nelle righe `19–43`, tranne nel filtro *Solo Preferiti*).
- **Disattivazione rapida**: imposta `sponsored.enabled: false` in `config.yml` (oppure `show-in-server-menu` / `show-in-players-menu` per singolo menu): gli slot e i pannelli laterali tornano automaticamente a disposizione dei warp normali (28 slot/pagina).
- **Doppia conferma anti-errore**:
  1. **Passo 1/2** (`Sponsorizza — Passo 1/2`): riepilogo con importo, durata, saldo BlazeCoins attuale/finale; **Continua** a sinistra (`slot 11`), **Annulla** a destra (`slot 15`).
  2. **Passo 2/2** (`Conferma Acquisto (2/2)`): posizioni **invertite** (**Annulla** a sinistra `11`, **CONFERMA E PAGA** a destra `15`) con ritardo minimo di `500ms` per rendere impossibile l'acquisto per doppio-click accidentale.
- **Transazioni sicure su `BlazeCommons3`**: usa il `VendorRegistry` ufficiale (`playerwarps_sponsor`) con `executeTransaction` eseguito in task asincrono (MongoDB + PubSub) e **rimborso automatico** (`CREDIT`) se lo slot viene occupato o il warp eliminato durante l'addebito.

```yml
sponsored:
  enabled: true
  show-in-server-menu: true
  show-in-players-menu: true
  cost-blazecoins: 250
  duration-hours: 168 # 7 giorni (0 = permanente)
  max-per-player: 1
  allow-extend: true
  require-rank-perk: false
  admin-free: true
```

---

## 🏆 Sistema di Rank (EBLCraft)

I privilegi sono completamente configurabili in `config.yml` sotto la sezione `ranks:`:

| Funzionalità | Utente (Default) | ◆ Diamante | ✦ Netherite | ✦ Staff (`admin`) |
|---|:---:|:---:|:---:|:---:|
| Aprire Warp del Server (con permesso EssentialsX) | ✅ | ✅ | ✅ | ✅ |
| Visitare Player Warps e usare preferiti/ordinamento | ✅ | ✅ | ✅ | ✅ |
| **Warp creabili** | `0` | **`2`** | **`5`** | **`∞`** |
| **Attesa teletrasporto** | `3s` | **`2s`** | **`1s`** | **`0s`** |
| **Cooldown teletrasporto** | `5s` | **`3s`** | **`0s`** | **`0s`** |
| Icona custom dalla mano (incluse teste) | ❌ | ✅ | ✅ | ✅ |
| Descrizione warp (max righe) | ❌ | ✅ (`3`) | ✅ (`6`) | ✅ (`∞`) |
| Codici colore classici (`&a`, `&6`, ...) | ❌ | ✅ | ✅ | ✅ |
| Colori HEX (`&#RRGGBB`) e gradienti | ❌ | ❌ | ✅ | ✅ |
| `allow-sponsored` (se `require-rank-perk: true`) | ❌ | ❌ | ✅ | ✅ |

> Di default `sponsored.require-rank-perk: false`: qualsiasi proprietario di un Player Warp può sponsorizzarlo in BlazeCoins. Impostandolo a `true`, solo i rank con `allow-sponsored: true` (es. Netherite) possono accedere alla vetrina.

### Setup rapido con LuckPerms

```text
# Rank Diamante
lp group diamante permission set playerwarps.rank.diamante true

# Rank Netherite
lp group netherite permission set playerwarps.rank.netherite true

# Esempio override limite personalizzato
lp user NomeGiocatore permission set playerwarps.limit.10 true
```

---

## 🔒 Scadenza Rank & Protezioni Anti-Abuso

### Scadenza Rank & Congelamento Warp (`rank-expiry`)
Quando il rank di un giocatore scade o scala verso il basso (anche mentre è **offline** via **LuckPerms**):
- I warp in eccesso **non vengono eliminati**: vengono marcati come **`sospesi`**, nascosti dalla lista pubblica/sponsor e resi non utilizzabili.
- In caso di downgrade (es. da `Netherite` `5` slot a `Diamante` `2` slot), restano attivi quelli con **più visite** (a parità, i più vecchi).
- Quando il giocatore rinnova il rank (o libera uno slot eliminandone uno attivo), i warp salvati si **riattivano automaticamente** mantenendo visite, icona, coordinate e descrizione.
- In **`I Miei Warp`** i warp sospesi restano visibili con badge rosso **`✖ SOSPESO`** (il proprietario può comunque consultarli o eliminarli).

### Protezioni Anti-Abuso "Home Extra" (`anti-home-abuse`)
Configurabili in `config.yml` per evitare che i Player Warps vengano usati come `/home` privati o gonfiati artificialmente:
- **No Visit-Farming del proprietario** (`count-owner-visits: false`) + cooldown visite per giocatore/warp (`visit-count-cooldown-seconds: 300`).
- **Cooldown TP del proprietario** (`owner-teleport-cooldown-seconds: 60`) o blocco totale (`allow-owner-teleport: false`).
- **Cooldown creazione/spostamento** (`create-cooldown-seconds: 300`, `move-cooldown-seconds: 600`).
- **Mondi disabilitati e distanza minima** (`disabled-worlds`, `min-distance-blocks`).
- **Annuncio pubblico alla creazione** (`announce-on-create: true`) con comando cliccabile in chat.

---

## 💻 Comandi

Comando principale: **`/pwarp`** (alias: `/pw`, `/playerwarp`, `/playerwarps`, `/pwarps`).

| Comando | Alias Italiani | Descrizione | Accesso |
|---|---|---|---|
| `/pwarp` | `/pwarp lista`, `list`, `menu`, `gui` | Apre la schermata iniziale (**Warp del Server + Sponsorizzati**) | Tutti |
| `/pwarp server` | `ufficiali`, `official`, `essentials` | Apre direttamente i **Warp del Server** | Tutti (con perm.) |
| `/pwarp players` | `player`, `giocatori` | Apre direttamente i **Player Warps** (ordinati per visite) | Tutti |
| `/pwarp <nome>` | — | Teletrasporto diretto al Player Warp indicato | Tutti |
| `/pwarp favorite <nome>` | `fav`, `preferito`, `preferiti` | Aggiunge o rimuove un warp dai preferiti | Tutti |
| `/pwarp info [giocatore]` | — | Mostra rank, quota warp (attivi/sospesi) e saldo BlazeCoins | Tutti (`[giocatore]` Staff) |
| `/pwarp help [pagina]` | `aiuto` | Mostra la guida cliccabile in chat | Tutti |
| `/pwarp set <nome>` | `crea`, `imposta`, `create` | Crea un warp nella tua posizione attuale | Rank / Staff |
| `/pwarp delete <nome>` | `elimina`, `rimuovi`, `del`, `remove` | Elimina un tuo warp (anche se sospeso) | Proprietario / Staff |
| `/pwarp rename <vecchio> <nuovo>` | `rinomina` | Rinomina o ricolora un tuo warp | Rank / Staff |
| `/pwarp move <nome>` | `sposta`, `setloc` | Aggiorna la posizione di un tuo warp | Rank / Staff |
| `/pwarp seticon <nome>` | `icona`, `icon` | Imposta l'icona dall'oggetto in mano (incluse teste) | Rank / Staff |
| `/pwarp desc <warp> <azione> ...` | `descrizione`, `description`, `setdesc` | Azioni: `add`/`aggiungi`, `set`/`imposta`, `remove`/`rimuovi`, `clear`/`pulisci` | Rank / Staff |
| `/pwarp manage` | `gestisci`, `miei` | Apre il menu di gestione dei tuoi warp (attivi e sospesi) | Rank / Proprietario |
| `/pwarp edit <nome>` | `modifica` | Apre l'editor visuale del warp | Proprietario / Staff |
| `/pwarp sponsor [nome] [ore]` | `sponsorizza`, `feature`, `evidenza` | Apre l'acquisto a doppia conferma in BlazeCoins (`[ore]` solo Staff) | Proprietario / Staff |
| `/pwarp unsponsor <nome>` | `rimuovisponsor`, `unfeature` | Rimuove un warp dagli slot sponsorizzati | Staff |
| `/pwarp sync` | `sincronizza` | Verifica i rank (online + offline LuckPerms) e sospende/riattiva i warp | Staff |
| `/pwarp reload [scope]` | `ricarica` | Ricarica `all`, `config`, `messages`, `guis`, `hooks`, `data` o azzera `cooldowns` (chiude automaticamente le GUI aperte) | Staff |

---

## 🔐 Permessi

| Permesso | Default | Descrizione |
|---|:---:|---|
| `playerwarps.use` | `true` | Teletrasporto ai Player Warps pubblici |
| `playerwarps.gui` | `true` | Apertura dei menu |
| `playerwarps.favorite` | `true` | Gestione dei warp preferiti |
| `playerwarps.serverwarps` | `true` | Accesso alla schermata Warp del Server (EssentialsX) |
| `playerwarps.sponsor` | `true` | Acquisto di slot sponsorizzati in BlazeCoins |
| `playerwarps.delete` | `true` | Eliminazione dei propri warp |
| `playerwarps.rank.diamante` | `false` | Assegna i privilegi del rank Diamante |
| `playerwarps.rank.netherite` | `false` | Assegna i privilegi del rank Netherite |
| `playerwarps.limit.<n>` | `false` | Imposta il limite numerico di warp (usa il valore più alto) |
| `playerwarps.limit.unlimited` | `false` | Rimuove il limite di warp creabili |
| `playerwarps.set` | `false` | Fallback per creare warp senza gruppo rank |
| `playerwarps.manage` | `false` | Apertura menu gestione senza rank |
| `playerwarps.rename` | `false` | Rinomina warp senza rank |
| `playerwarps.seticon` | `false` | Impostazione icona personalizzata |
| `playerwarps.description` | `false` | Modifica descrizione del warp |
| `playerwarps.color` | `false` | Uso codici colore classici (`&a`-`&f`) |
| `playerwarps.hex` | `false` | Uso HEX (`&#RRGGBB`) e gradienti MiniMessage |
| `playerwarps.feature` | `false` | Sponsorizzazione quando `sponsored.require-rank-perk: true` |
| `playerwarps.bypass.delay` | `false` | Teletrasporto istantaneo |
| `playerwarps.bypass.cooldown` | `false` | Rimozione del cooldown |
| `playerwarps.bypass.cost` | `false` | Esenzione dai costi opzionali di creazione |
| `playerwarps.admin` | `op` | Accesso completo di amministrazione |

---

## ⚙️ File di configurazione e dipendenze

### Dipendenze
- **Richieste**: **Paper 26.3+** con **Java 25** (`folia-supported: false`)
- **Opzionali (Soft-depend)**:
  - **EssentialsX** — Sincronizza i Warp del Server (rispetta `per-warp-permission` / `essentials.warps.<nome>`)
  - **BlazeCommons3** — Abilita i pagamenti e il saldo **BlazeCoins** per gli slot sponsorizzati
  - **LuckPerms** — Rilevamento automatico dei gruppi rank (primario ed ereditati)
  - **Vault** — Economia opzionale per costi creazione e fallback gruppi

### File in `plugins/PlayerWarps/`
- `config.yml`, `messages.yml`
- `guis/server_warps_menu.yml` (schermata iniziale + riga Sponsorizzati in basso `37–43`, pannelli `36, 44`)
- `guis/main_menu.yml` (menu secondario Player Warps + riga Sponsorizzati in alto `10–16`, pannelli `9, 17`)
- `guis/manage_menu.yml` (gestione personale)
- `guis/edit_menu.yml` (editor visuale)
- `warps.yml`, `favorites.yml`, `sponsored.yml` (migrazione automatica da `featured.yml` se presente)

---

## 🛠️ Compilazione e CI/CD

```bash
./gradlew clean test build
```

Output: `build/libs/PlayerWarps-2.0.0.jar`.

Flusso EBLPlugins: branch feature → PR verso **`DEV`** (`.github/workflows/dev.yml`) → merge commit su **`main`** (`.github/workflows/release.yml` su runner self-hosted `eblcraft-ci` con `PlayerWarps.jar` e `SHA256SUMS.txt`).

---

<div align="center">
  <sub>Mantenuto da <strong><a href="https://github.com/EBLPlugins">EBLPlugins</a></strong> per <strong><a href="https://eblcraft.it/">EBLCraft</a></strong> · Basato su <a href="https://github.com/onlyarial/Player-Warps">onlyarial/Player-Warps</a>.</sub>
</div>
