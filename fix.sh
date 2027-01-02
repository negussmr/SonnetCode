( set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
git pull --ff-only

# sign in with your own account (the Codespaces token can't set secrets)
unset GITHUB_TOKEN GH_TOKEN
gh auth status >/dev/null 2>&1 || gh auth login -h github.com -p https -w -s workflow
gh auth setup-git

# 64-bit only: swap the two-ABI loop for two arm64 runs
F=.github/workflows/build.yml
RUN='          docker run --rm --platform linux/arm64 -v "$PWD:/w" alpine:3.20 sh /w/tools'
sed -i "/for pair in/,/^ *done *\$/c\\
\\${RUN}/toolchain.sh arm64-v8a\\
\\${RUN}/test.sh arm64-v8a
s/ tc-armeabi-v7a\.zip//" "$F"

# signing key: made only if the repo has none yet
SECRETS=$(gh secret list)
if ! grep -q '^SIGNING_KEY' <<<"$SECRETS"; then
  [ ! -e ~/sonnet.jks ] || { echo "Move the old ~/sonnet.jks first"; exit 1; }
  PASS=$(openssl rand -hex 24)
  (umask 077; echo "$PASS" > ~/sonnet-pass.txt)
  keytool -genkeypair -keystore ~/sonnet.jks -alias sonnet -keyalg RSA -keysize 4096 \
    -validity 10000 -storepass "$PASS" -keypass "$PASS" -dname "CN=Sonnetcode"
  base64 < ~/sonnet.jks | tr -d '\n' | gh secret set SIGNING_KEY
  printf %s "$PASS" | gh secret set SIGNING_PASS
  echo "BACK UP ~/sonnet.jks and ~/sonnet-pass.txt"
fi

# stop publishing the old .p12
git rm -q --ignore-unmatch app/sonnetcode.p12
grep -qxF '*.p12' .gitignore || echo '*.p12' >> .gitignore

git add "$F" .gitignore
git diff --cached --quiet || git commit -qm "Build 64-bit only, remove committed key"
git push

# watch the build; print the errors if it fails
sleep 15
ID=$(gh run list -w build.yml -c "$(git rev-parse HEAD)" -L1 --json databaseId -q '.[0].databaseId')
gh run watch "$ID" --exit-status || gh run view "$ID" --log-failed | tail -40
)
