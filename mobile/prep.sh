#!/bin/bash
# Pregătește fișierele web pentru aplicația nativă, din site-ul construit (rădăcina depozitului).
# - copiază aplicația și textele legale în www/
# - pune biblioteca de conectare la server în aplicație, în loc de jsDelivr (S3: nu mai depinde de un CDN)
set -e
cd "$(dirname "$0")"
R=..
rm -rf www && mkdir -p www/vendor
cp $R/index.html $R/i18n-en.js $R/manifest.webmanifest www/
cp -r $R/fonts $R/icons www/
for f in confidentialitate privacy termeni terms rambursare refunds cookie cookies stergerea-datelor data-deletion; do cp $R/$f.html www/; done
cp node_modules/@supabase/supabase-js/dist/umd/supabase.js www/vendor/supabase.js
sed -i 's#https://cdn.jsdelivr.net/npm/@supabase/supabase-js@2.45.4/dist/umd/supabase.js#vendor/supabase.js#; s# https://cdn.jsdelivr.net##g' www/index.html
grep -q 'src="vendor/supabase.js"' www/index.html
! grep -q 'cdn.jsdelivr.net' www/index.html
echo "www gata: $(du -sh www | cut -f1)"
