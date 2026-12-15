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
# 1.41: site-ul folosește deja biblioteca de pe site (vendor/supabase-<versiune>.js); aici vine din pachetul npm fixat, cu aceeași versiune
L=$(grep -o 'src="vendor/supabase-[0-9.]*\.js"' www/index.html | cut -d'"' -f2)
[ "$L" = "vendor/supabase-$(node -p "require('@supabase/supabase-js/package.json').version").js" ]
cp node_modules/@supabase/supabase-js/dist/umd/supabase.js "www/$L"
! grep -q 'cdn.jsdelivr.net' www/index.html
# versiunea acestei compilări și amprenta părții native (pluginuri, configurare): aplicația le compară cu ultima versiune publicată
NK=$(node -e "const p=require('./package.json');console.log(JSON.stringify(p.dependencies))" | cat - capacitor.config.json google-services.json android-sdk.txt $(find native -type f | sort) | sha256sum | cut -c1-12)
VN=$(node -p "require('./package.json').version.split('.').slice(0,2).join('.')")
BUILD="${LT_BUILD:-$VN.0}"
sed -i "s#<head>#<head><script>window.LT_BUILD=\"$BUILD\";window.LT_NATIVE=\"$NK\"</script>#" www/index.html
grep -q "LT_NATIVE=\"$NK\"" www/index.html
echo "$BUILD" > www/.build; echo "$NK" > www/.native
echo "www gata: $(du -sh www | cut -f1), versiunea $BUILD, nativ $NK"
