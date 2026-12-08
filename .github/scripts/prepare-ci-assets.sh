#!/usr/bin/env bash
set -euo pipefail

# Ensure ImageMagick convert is available for generating fallback binary assets on CI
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

# 3. Generated drawable assets (if omitted from GitHub export)
DRAWABLE_DIR="app/src/main/res/drawable"
mkdir -p "$DRAWABLE_DIR"

ICON_SRC="$DRAWABLE_DIR/ic_cbt_foreground_1796716108647.jpg"
if [ ! -s "$ICON_SRC" ]; then
  convert -size 512x512 xc:'#1A3880' \
    -fill '#FFFFFF' -draw "polygon 256,165 415,240 256,310 97,240" \
    -fill '#FFFFFF' -draw "rectangle 175,275 337,355" \
    -fill '#F59E0B' -draw "polygon 256,88 276,142 330,162 276,182 256,236 236,182 182,162 236,142" \
    "$ICON_SRC"
fi

HERO_SRC="$DRAWABLE_DIR/img_cbt_hero_1796716109118.jpg"
if [ ! -s "$HERO_SRC" ]; then
  convert -size 1280x720 gradient:'#0F172A-#1E3A8A' \
    -fill '#2563EB' -draw "circle 1050,200 1050,50" \
    -fill '#F59E0B' -draw "polygon 980,140 1005,190 1055,215 1005,240 980,290 955,240 905,215 955,190" \
    "$HERO_SRC"
fi

# 4. Mipmap launcher PNGs (remove default .webp if missing PNGs)
RES_DIR="app/src/main/res"
for spec in mdpi:48 hdpi:72 xhdpi:96 xxhdpi:144 xxxhdpi:192; do
  dir="$RES_DIR/mipmap-${spec%:*}"
  size="${spec#*:}"
  mkdir -p "$dir"
  if [ ! -s "$dir/ic_launcher.png" ]; then
    convert "$ICON_SRC" -resize "${size}x${size}!" "PNG32:$dir/ic_launcher.png"
  fi
  rm -f "$dir/ic_launcher.webp"

  if [ ! -s "$dir/ic_launcher_round.png" ]; then
    radius=$((size / 2))
    convert "$ICON_SRC" -resize "${size}x${size}!" \
      \( -size "${size}x${size}" xc:none -fill white \
         -draw "circle $radius,$radius $radius,0" \) \
      -alpha set -compose DstIn -composite "PNG32:$dir/ic_launcher_round.png"
  fi
  rm -f "$dir/ic_launcher_round.webp"
done

# 5. Optional google-services.json from GitHub Secret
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
