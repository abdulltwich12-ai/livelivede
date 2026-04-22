# Live Test Checklist

Questa checklist serve a verificare dal telefono se le ottimizzazioni live stanno lavorando bene.

## Test 1 - Host In Wi-Fi Buono

1. Apri l'app sul telefono host.
2. Vai in impostazioni live e seleziona `Alta`.
3. Avvia la live sotto Wi-Fi stabile.
4. Controlla nel pannello debug host:
   - `quality=high`
   - `event=rtmp_live`
   - `applied=1080x1920 @30fps` oppure fallback minore se il device limita
   - `bitrate` che sale sopra circa `3000000`
   - `reconnect=0`
5. Da un viewer apri la live e verifica che parta entro pochi secondi.

## Test 2 - Host In Rete Mobile

1. Disattiva il Wi-Fi sull'host.
2. Mantieni il preset `Alta` o `Bilanciata`.
3. Avvia la live.
4. Verifica che il sistema faccia partire una config piu` prudente:
   - `quality` resta quello selezionato
   - `applied` puo` essere `720x1280` o `540x960`
   - `event` deve arrivare a `rtmp_live`
5. Se la live non parte al primo colpo, osserva se il tentativo successivo completa l'avvio senza blocchi.

## Test 3 - Viewer Latenza

1. Apri la live da un secondo telefono.
2. Parla o fai un gesto evidente davanti alla camera.
3. Misura a occhio il ritardo viewer.
4. Obiettivo realistico HLS mobile:
   - buono: circa 2-5 secondi
   - accettabile: circa 5-8 secondi
   - oltre 8 secondi: da investigare lato VPS/rete

## Se Vedi Problemi

- `event=rtmp_failed`: problema di rete o RTMP
- `bitrate=0` fisso: encoder o connessione non partita davvero
- `reconnect` cresce: rete instabile o VPS non raggiungibile
- playback parte tardi ma host e` live: problema viewer/HLS/Caddy/SRS

## URL Da Controllare Sulla VPS

- `https://TUO_DOMINIO/`
- `https://TUO_DOMINIO/stream-config?userId=test`
- `wss://TUO_DOMINIO/ws`
- `https://TUO_DOMINIO/live/NOME_STREAM.m3u8`
