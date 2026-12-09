#!/usr/bin/env bash
set -euo pipefail

# Ensure ImageMagick convert is available for generating fallback mipmap PNGs on CI
if ! command -v convert >/dev/null 2>&1; then
  sudo apt-get update -qq
  sudo apt-get install -y -qq imagemagick
fi

# 1. Debug keystore
if [ ! -f debug.keystore ]; then
  if [ -f debug.keystore.base64 ]; then
    base64 -d debug.keystore.base64 > debug.keystore
  else
    keytool -genkey -v -keystore debug.keystore \
      -storepass android -alias androiddebugkey -keypass android \
      -keyalg RSA -keysize 2048 -validity 10000 \
      -dname "CN=Android Debug,O=Android,C=US"
  fi
fi

# 2. Bundled Google Fonts (res/font/*.ttf)
FONT_DIR="app/src/main/res/font"
mkdir -p "$FONT_DIR"

FALLBACK_TTF="$(find /usr/share/fonts -type f -name '*.ttf' 2>/dev/null | head -n 1 || true)"

if [ ! -s "$FONT_DIR/plus_jakarta_sans.ttf" ]; then
  curl -fsSL "https://github.com/google/fonts/raw/main/ofl/plusjakartasans/PlusJakartaSans%5Bwght%5D.ttf" \
    -o "$FONT_DIR/plus_jakarta_sans.ttf" \
    || { [ -n "$FALLBACK_TTF" ] && cp "$FALLBACK_TTF" "$FONT_DIR/plus_jakarta_sans.ttf"; }
fi

if [ ! -s "$FONT_DIR/jetbrains_mono.ttf" ]; then
  curl -fsSL "https://github.com/google/fonts/raw/main/ofl/jetbrainsmono/JetBrainsMono%5Bwght%5D.ttf" \
    -o "$FONT_DIR/jetbrains_mono.ttf" \
    || { [ -n "$FALLBACK_TTF" ] && cp "$FALLBACK_TTF" "$FONT_DIR/jetbrains_mono.ttf"; }
fi

# 3. Mipmap launcher PNGs for pre-API-26 compatibility (adaptive XMLs handle API 26+)
ICON_TMP="/tmp/cerdascbt_launcher_src.png"
convert -size 288x288 xc:'#1E3A8A' \
  -fill '#FFFFFF' -draw "polygon 144,75 224,115 144,155 64,115" \
  -fill '#E2E8F0' -draw "rectangle 100,140 188,185" \
  -fill '#F59E0B' -draw "polygon 144,44 154,68 178,78 154,88 144,112 134,88 110,78 134,68" \
  "PNG32:$ICON_TMP"

RES_DIR="app/src/main/res"
for spec in mdpi:48 hdpi:72 xhdpi:96 xxhdpi:144 xxxhdpi:192; do
  dir="$RES_DIR/mipmap-${spec%:*}"
  size="${spec#*:}"
  mkdir -p "$dir"
  if [ ! -s "$dir/ic_launcher.png" ]; then
    convert "$ICON_TMP" -resize "${size}x${size}!" "PNG32:$dir/ic_launcher.png"
  fi
  rm -f "$dir/ic_launcher.webp"

  if [ ! -s "$dir/ic_launcher_round.png" ]; then
    radius=$((size / 2))
    convert "$ICON_TMP" -resize "${size}x${size}!" \
      \( -size "${size}x${size}" xc:none -fill white \
         -draw "circle $radius,$radius $radius,0" \) \
      -alpha set -compose DstIn -composite "PNG32:$dir/ic_launcher_round.png"
  fi
  rm -f "$dir/ic_launcher_round.webp"
done
rm -f "$ICON_TMP"

# 4. Optional google-services.json from GitHub Secret
if [ -n "${GOOGLE_SERVICES_JSON:-}" ]; then
  trimmed="${GOOGLE_SERVICES_JSON#"${GOOGLE_SERVICES_JSON%%[![:space:]]*}"}"
  if [[ "$trimmed" == \{* ]]; then
    printf '%s\n' "$GOOGLE_SERVICES_JSON" > app/google-services.json
  else
    printf '%s' "$GOOGLE_SERVICES_JSON" | base64 -d > app/google-services.json
  fi
elif [ ! -f app/google-services.json ]; then
  echo "::warning::app/google-services.json is missing. Add GOOGLE_SERVICES_JSON to GitHub Secrets so Firebase AI Logic works in the built APK."
fi

# 5. recaptcha_site_key for Release App Check
trimmed_recaptcha="$(printf '%s' "${RECAPTCHA_SITE_KEY:-}" | tr -d '[:space:]')"
if [ -n "$trimmed_recaptcha" ]; then
  cat > app/src/main/res/values/firebase_applet_config.xml <<EOF
<?xml version="1.0" encoding="utf-8" standalone="no"?>
<resources>
    <string name="recaptcha_site_key" translatable="false">${trimmed_recaptcha}</string>
</resources>
EOF
fi

has_recaptcha_key="false"
if grep -rq 'name="recaptcha_site_key"' app/src/main/res/values 2>/dev/null; then
  has_recaptcha_key="true"
else
  echo "::warning::recaptcha_site_key is missing. Add RECAPTCHA_SITE_KEY to GitHub Secrets (or commit app/src/main/res/values/firebase_applet_config.xml) so Release APK App Check works."
fi

if [ "${REQUIRE_RELEASE_APP_CHECK:-false}" = "true" ]; then
  if [ ! -f app/google-services.json ]; then
    echo "::error::app/google-services.json is missing. Add GOOGLE_SERVICES_JSON to GitHub Secrets before building a Release APK."
    exit 1
  fi
  if [ "$has_recaptcha_key" != "true" ]; then
    echo "::error::recaptcha_site_key is missing. Add RECAPTCHA_SITE_KEY to GitHub Secrets (value from app/src/main/res/values/firebase_applet_config.xml) before building a Release APK, otherwise Firebase App Check will reject Gemini AI requests."
    exit 1
  fi
fi

