<div align="center">
  <a href="https://eblcraft.it/">
    <img src="https://raw.githubusercontent.com/EBLPlugins/.github/main/profile/assets/banner.svg" width="100%" alt="EBLPlugins — PlayerWarps">
  </a>

  <br><br>

  <h1>✦ PlayerWarps — EBLCraft Edition</h1>
  <p>
    <strong>Sistema premium di Player Warps e Warp del Server (EssentialsX) per EBLCraft.</strong><br>
    Localizzato in italiano, integrato con i rank <strong>Diamante</strong> e <strong>Netherite</strong> e aggiornato a <strong>Paper 26.3</strong> &amp; <strong>Java 25</strong>.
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

- **Supporto nativo Paper 26.3 &amp; Java 25** — API Adventure 5.2 / MiniMessage senza `ChatColor` deprecati, `PlayerProfile` asincroni per le teste custom e Gradle 9.9.4.
- **Sistema Rank EBLCraft** — Tutti i giocatori possono sfogliare i menu, visitare i warp e usare i preferiti; creazione, personalizzazione ed evidenza sono riservate ai rank **Diamante** e **Netherite** (riconosciuti via **LuckPerms**, fallback **Vault** o permessi diretti).
- **Integrazione EssentialsX (Warp del Server)** — Scheda dedicata e visivamente separata con i soli warp ufficiali di EssentialsX per cui il giocatore possiede i permessi (`per-warp-permission` supportato automaticamente).
- **GUI Premium Multi-Menu** — Design pulito e moderno ispirato a *Ultimate Warps* con etichette in *Small Caps*, palette EBLCraft, ordinamento dinamico, filtro preferiti, editor visuale completo e conferma di eliminazione.
- **Teletrasporto Animato** — BossBar progressiva, Title/Subtitle, ActionBar, vortice di particelle ed effetti sonori configurabili separatamente per Player Warps e Warp del Server, con annullamento su movimento o danno.
- **Traduzione Italiana Completa** — Messaggi, GUI, aiuto cliccabile, config e documentazione in italiano, mantenendo `/pwarp` e i subcomandi inglesi standard affiancati da alias italiani.
- **Sicurezza e Performance** — Protezione anti-trappola (`SafeLocation`), sanitizzazione dei tag Adventure per impedire exploit (`<click>`, `<hover>`, `<obf>`), protezione contro il consumo di item custom nei costi, salvataggi YAML asincroni con flush su arresto e blocco del drag nelle GUI.

---

## 🏆 Sistema di Rank (EBLCraft)

I privilegi sono completamente configurabili in `config.yml` sotto la sezione `ranks:`. La priorità viene risolta automaticamente dal rank più alto posseduto dal giocatore.

| Funzionalità | Utente (Default) | ◆ Diamante | ✦ Netherite | ✦ Staff (`admin`) |
|---|:---:|:---:|:---:|:---:|
| Aprire GUI e visitare Player Warps | ✅ | ✅ | ✅ | ✅ |
| Warp del Server (EssentialsX con permesso) | ✅ | ✅ | ✅ | ✅ |
| Preferiti e ordinamento | ✅ | ✅ | ✅ | ✅ |
| **Warp creabili** | `0` | **`2`** | **`5`** | **`∞`** |
| **Attesa teletrasporto** | `3s` | **`2s`** | **`1s`** | **`0s`** |
| **Cooldown teletrasporto** | `5s` | **`3s`** | **`0s`** | **`0s`** |
| Icona custom dalla mano (incluse teste) | ❌ | ✅ | ✅ | ✅ |
| Descrizione warp (max righe) | ❌ | ✅ (`3`) | ✅ (`6`) | ✅ (`∞`) |
| Codici colore classici (`&a`, `&6`, ...) | ❌ | ✅ | ✅ | ✅ |
| Colori HEX (`&#RRGGBB`) e gradienti | ❌ | ❌ | ✅ | ✅ |
| Warp **In Evidenza** (Featured) | ❌ | ❌ | ✅ | ✅ |

> **Nota**: i giocatori senza rank che provano a creare un warp o cliccano sul pulsante dorato nel menu ricevono un messaggio con link cliccabile verso **`https://store.eblcraft.it`**. Se un giocatore aveva un warp e il suo rank scade, può comunque eliminarlo tramite `/pwarp delete`.

### Setup rapido con LuckPerms

Il plugin rileva automaticamente i gruppi LuckPerms **`diamante`** e **`netherite`**. In alternativa (o per override mirati), puoi assegnare i permessi:

```text
# Rank Diamante
lp group diamante permission set playerwarps.rank.diamante true

# Rank Netherite
lp group netherite permission set playerwarps.rank.netherite true

# Esempio override limite personalizzato (prevale se maggiore del rank)
lp user NomeGiocatore permission set playerwarps.limit.10 true
```

---

## 🧭 Integrazione Warp del Server (EssentialsX)

Se **EssentialsX** è installato e `server-warps.enabled: true`:

- La riga superiore delle GUI mostra due schede navigabili con un click: **Warp del Server** (tema viola/oro) e **Player Warps** (tema ciano/arancione).
- Il menu **Warp del Server** rispetta `per-warp-permission` di EssentialsX e mostra solo i warp per cui il giocatore possiede `essentials.warps.<nome>` (e `essentials.warp` se `require-base-permission: true`).
- I nomi dei warp ricevono automaticamente icone coerenti (`spawn`, `mercato`/`shop`, `arena`/`pvp`, `crate`, `nether`, `end`, ecc.).

Puoi nascondere o personalizzare ogni warp ufficiale in `config.yml`:

```yml
server-warps:
  enabled: true
  require-base-permission: true
  teleport-via-essentials: false
  hidden-warps:
    - debug_area
  overrides:
    spawn:
      name: "<gradient:#F5A347:#F1DFBB><b>Spawn</b></gradient>"
      icon: "NETHER_STAR"
      order: 1
      description:
        - "<#B8C8D4>Il cuore pulsante di EBLCraft!"
```

---

## 💻 Comandi

Comando principale: **`/pwarp`** (alias: `/pw`, `/playerwarp`, `/playerwarps`, `/pwarps`).

| Comando | Alias Italiani | Descrizione | Accesso |
|---|---|---|---|
| `/pwarp` | `/pwarp lista`, `list`, `menu`, `gui` | Apre il menu principale dei Player Warps | Tutti |
| `/pwarp server` | `ufficiali`, `official`, `essentials` | Apre la scheda Warp del Server (EssentialsX) | Tutti (con perm.) |
| `/pwarp <nome>` | — | Teletrasporto diretto al Player Warp indicato | Tutti |
| `/pwarp favorite <nome>` | `fav`, `preferito`, `preferiti` | Aggiunge o rimuove un warp dai preferiti | Tutti |
| `/pwarp info [giocatore]` | — | Mostra rank, quota warp e privilegi sbloccati | Tutti (`[giocatore]` Staff) |
| `/pwarp help [pagina]` | `aiuto` | Mostra la guida cliccabile in chat | Tutti |
| `/pwarp set <nome>` | `crea`, `imposta`, `create` | Crea un warp nella tua posizione attuale | Rank / Staff |
| `/pwarp delete <nome>` | `elimina`, `rimuovi`, `del`, `remove` | Elimina un tuo warp | Proprietario / Staff |
| `/pwarp rename <vecchio> <nuovo>` | `rinomina` | Rinomina o ricolora un tuo warp | Rank / Staff |
| `/pwarp move <nome>` | `sposta`, `setloc` | Aggiorna la posizione di un tuo warp | Rank / Staff |
| `/pwarp seticon <nome>` | `icona`, `icon` | Imposta l'icona dall'oggetto in mano (incluse teste) | Rank / Staff |
| `/pwarp desc <warp> <azione> ...` | `descrizione`, `description`, `setdesc` | Azioni: `add`/`aggiungi`, `set`/`imposta`, `remove`/`rimuovi`, `clear`/`pulisci` | Rank / Staff |
| `/pwarp manage` | `gestisci`, `miei` | Apre il menu di gestione dei tuoi warp | Rank / Proprietario |
| `/pwarp edit <nome>` | `modifica` | Apre l'editor visuale del warp | Proprietario / Staff |
| `/pwarp feature <nome>` | `evidenza`, `setfeatured` | Mette un warp tra quelli in evidenza | Netherite / Staff |
| `/pwarp unfeature <nome>` | `rimuovievidenza` | Rimuove un warp dagli slot in evidenza | Staff |
| `/pwarp reload` | `ricarica` | Ricarica config, messaggi, GUI, hook e dati | Staff |

---

## 🔐 Permessi

| Permesso | Default | Descrizione |
|---|:---:|---|
| `playerwarps.use` | `true` | Teletrasporto ai Player Warps pubblici |
| `playerwarps.gui` | `true` | Apertura del menu principale |
| `playerwarps.favorite` | `true` | Gestione dei warp preferiti |
| `playerwarps.serverwarps` | `true` | Apertura della scheda Warp del Server |
| `playerwarps.delete` | `true` | Eliminazione dei propri warp |
| `playerwarps.rank.diamante` | `false` | Assegna i vantaggi del rank Diamante |
| `playerwarps.rank.netherite` | `false` | Assegna i vantaggi del rank Netherite |
| `playerwarps.limit.<n>` | `false` | Imposta il limite numerico di warp (usa il valore più alto) |
| `playerwarps.limit.unlimited` | `false` | Rimuove il limite di warp creabili |
| `playerwarps.set` | `false` | Fallback per creare warp senza gruppo rank |
| `playerwarps.manage` | `false` | Apertura menu di gestione senza rank |
| `playerwarps.rename` | `false` | Rinomina warp senza rank |
| `playerwarps.seticon` | `false` | Impostazione icona personalizzata |
| `playerwarps.description` | `false` | Modifica descrizione del warp |
| `playerwarps.color` | `false` | Uso codici colore classici (`&a`-`&f`) |
| `playerwarps.hex` | `false` | Uso HEX (`&#RRGGBB`) e gradienti MiniMessage |
| `playerwarps.feature` | `false` | Inserimento warp in evidenza |
| `playerwarps.bypass.delay` | `false` | Teletrasporto istantaneo |
| `playerwarps.bypass.cooldown` | `false` | Rimozione del cooldown |
| `playerwarps.bypass.cost` | `false` | Esenzione dai costi opzionali (se attivi) |
| `playerwarps.admin` | `op` | Accesso completo di amministrazione |

---

## ⚙️ File di configurazione e placeholder

Tutti i file vengono generati automaticamente in `plugins/PlayerWarps/`:

- `config.yml` — Impostazioni generali, rank (`ranks`), EssentialsX (`server-warps`), effetti di teletrasporto (`teleport`), nomi mondi (`world-naming`), costi opzionali (`costs`, **disabilitati di default**) e update checker.
- `messages.yml` — Tutti i testi di chat, prompt cliccabili e pagine di aiuto in formato MiniMessage.
- `guis/main_menu.yml` — Layout del browser Player Warps (54 slot).
- `guis/server_warps_menu.yml` — Layout della scheda Warp del Server (54 slot).
- `guis/manage_menu.yml` — Layout di gestione personale (54 slot).
- `guis/edit_menu.yml` — Layout dell'editor visuale del singolo warp (36 slot).
- `warps.yml`, `favorites.yml`, `featured.yml` — Dati persistenti (salvati in modo asincrono).

### Placeholder supportati nelle GUI

- **Warp**: `%warp%`, `%warp_plain%`, `%owner%`, `%owner_tag%`, `%rank_badge%`, `%world%`, `%world_raw%`, `%visits%`, `%x%`, `%y%`, `%z%`, `%description%`, `%favorite_star%`, `%favorite_status%`, `%featured_badge%`, `%edit_hint%`
- **Menu & Giocatore**: `%page%`, `%page_display%`, `%previous_page%`, `%next_page%`, `%total_pages%`, `%owned_warps%`, `%max_warps%`, `%total_warps%`, `%rank%`, `%sort_mode%`, `%favorites_state%`, `%featured_cost%`, `%store_url%`

---

## 🔌 Dipendenze

- **Richieste**: Server **Paper 26.3+** (o fork compatibili) con **Java 25**
- **Opzionali (Soft-depend)**:
  - **LuckPerms** — Rilevamento automatico dei gruppi rank (primario ed ereditati)
  - **Vault** — Economia per eventuali costi opzionali e fallback gruppi
  - **EssentialsX** — Sincronizzazione della scheda *Warp del Server*

> **Folia**: non supportato (`folia-supported: false`).

---

## 🛠️ Compilazione e CI/CD

### Build locale

```bash
./gradlew clean test build
```

Il plugin compilato viene generato in:

```text
build/libs/PlayerWarps-2.0.0.jar
```

### Flusso di sviluppo e rilascio (EBLPlugins)

1. Creare un branch di feature e aprire una Pull Request verso **`DEV`** (verifica automatica su `eblcraft-ci` tramite `.github/workflows/dev.yml`).
2. Promuovere **`DEV` → `main`** con un **merge commit** (mantenendo sempre il ramo `DEV`).
3. `.github/workflows/release.yml` compila ed esegue i test su runner self-hosted **`eblcraft-ci`** con JDK 25 e pubblica una GitHub Release numerica contenente `PlayerWarps.jar` e `SHA256SUMS.txt` compatibile con **EBL PluginManager**.

---

<div align="center">
  <sub>Mantenuto da <strong><a href="https://github.com/EBLPlugins">EBLPlugins</a></strong> per <strong><a href="https://eblcraft.it/">EBLCraft</a></strong> · Basato sulla fork originale di <a href="https://github.com/onlyarial/Player-Warps">onlyarial/Player-Warps</a>.</sub>
</div>
