#!/bin/sh
# Свой git-репозиторий на VDS вместо GitHub. Запуск один раз на сервере: sudo sh server/selfhost-git.sh
# После этого код обновляется так (с твоего компьютера, Windows PowerShell / Linux / macOS):
#   git remote add vds ssh://root@IP_VDS/opt/BlackDemon.git
#   git push vds platform           # сервер пересоберётся сам через ~10 секунд
set -eu
REPO="${REPO_DIR:-/opt/BlackDemon}"
BARE="${GIT_BARE:-/opt/BlackDemon.git}"
BR="${UPDATE_BRANCH:-platform}"
command -v git >/dev/null || { apt-get update -qq && apt-get install -y -qq git; }
if [ ! -d "$BARE" ]; then
  git init -q --bare "$BARE"
  echo "создан $BARE"
fi
# код мог быть склонирован с --depth 1 — принимаем и неполную историю
git -C "$BARE" config receive.shallowUpdate true
git -C "$REPO" config --global --add safe.directory '*' || true
# текущий код сервера — в свой репозиторий (история сохраняется)
git -C "$REPO" push -q "$BARE" "HEAD:refs/heads/$BR"
git -C "$BARE" symbolic-ref HEAD "refs/heads/$BR"
# дальше сервер берёт обновления только отсюда
git -C "$REPO" remote set-url origin "$BARE" 2>/dev/null || git -C "$REPO" remote add origin "$BARE"
# хук: после push сразу просим автообновление забрать версию (не ждать интервала)
cat > "$BARE/hooks/post-receive" <<HOOK
#!/bin/sh
while read old new ref; do
  [ "\$ref" = "refs/heads/$BR" ] && echo now > "$REPO/server/data/update-request" && echo "BlackDemon: обновление сервера запущено"
done
HOOK
chmod +x "$BARE/hooks/post-receive"
IP=$(curl -4 -fsS --max-time 5 https://api.ipify.org 2>/dev/null || hostname -I | cut -d' ' -f1)
echo
echo "✔ Свой репозиторий готов: $BARE (ветка $BR). GitHub серверу больше не нужен."
echo "  На своём компьютере (один раз):  git remote add vds ssh://root@$IP$BARE"
echo "  Дальше обновление сервера:       git push vds $BR"
echo "  Перезапусти автообновление:      cd $REPO/server && docker compose up -d updater"
