# Live Minimal VPS Bundle

Questo repository e` sicuro da caricare su GitHub e pronto per il deploy su VPS.

## Contenuto

- `docker-compose.yml`: stack completo VPS con fallback sicuri per evitare warning di env mancanti e conflitti sulla porta RTMP 1935
- `runtime.env.example`: file modello da copiare in `runtime.env`
- `provider-env.txt`: variabili sicure di esempio da usare come base nel provider
- `server/`: backend realtime Ktor + PostgreSQL
- `infra/`: Caddy HTTPS + SRS RTMP/HLS
- `deploy.sh`: deploy manuale rapido su VPS
- `LIVE-TEST-CHECKLIST.md`: checklist pratica per testare host e viewer

## Sicuro Per GitHub

Questa cartella non contiene piu` credenziali reali.

- `runtime.env` non e` incluso nel repository
- `provider-env.txt` contiene solo valori placeholder
- `docker-compose.yml` ha fallback di default per evitare warning in fase di build
- la porta RTMP pubblica di default e` `1936`, cosi` eviti il conflitto con servizi che occupano `1935`
- puoi pubblicare anche su repository pubblico senza esporre password

## Importante

I fallback nel compose servono solo a evitare warning e a rendere il deploy piu` pulito.
Per avere un servizio funzionante devi comunque inserire nel provider i valori reali del tuo dominio e delle credenziali database.

Se vuoi usare la porta RTMP standard `1935`, prima devi liberarla sulla VPS.
Se non puoi liberarla, lascia `1936` anche nell'app e nelle env del provider.

## Come Preparare La VPS

### Opzione 1: provider con pannello environment

1. Carica il repository su GitHub.
2. Nel provider usa `docker-compose.yml`.
3. Inserisci nel pannello environment i valori reali partendo da `provider-env.txt`.
4. Avvia il deploy dal link GitHub.

### Opzione 2: deploy manuale su VPS

```bash
cp runtime.env.example runtime.env
nano runtime.env
chmod +x deploy.sh
./deploy.sh
```

Il file `runtime.env` resta locale sulla VPS e non va committato.

## Variabili Da Compilare Con I Valori Reali

- `PUBLIC_DOMAIN`
- `ACME_EMAIL`
- `POSTGRES_DB`
- `POSTGRES_USER`
- `POSTGRES_PASSWORD`
- `DB_URL`
- `DB_USER`
- `DB_PASSWORD`
- `STREAM_HOST`
- `STREAM_RTMP_PORT`
- `STREAM_APP`
- `STREAM_PUBLIC_RTMP_BASE_URL`
- `STREAM_PUBLIC_PLAYBACK_BASE_URL`

## URL Attesi Dopo Il Deploy

- `https://TUO_DOMINIO/`
- `https://TUO_DOMINIO/stream-config?userId=test`
- `wss://TUO_DOMINIO/ws`
- `rtmp://TUO_DOMINIO:1936/live`

## Nota

Se vuoi, nel prossimo passo posso anche prepararti i valori reali esatti da incollare nel pannello VPS, uno per uno.