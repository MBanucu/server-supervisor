#!/data/data/com.termux/files/usr/bin/sh
# Idempotent health check / repair for the supervised services on the phone.
# Called by the Server Supervisor Android app via Termux RUN_COMMAND.
PREFIX=/data/data/com.termux/files/usr
export SVDIR=$PREFIX/var/service
export LOGDIR=$PREFIX/var/log
export PATH=$PREFIX/bin:$HOME/bin:$PATH
"$PREFIX/bin/termux-wake-lock" 2>/dev/null
if ! "$PREFIX/bin/pgrep" -f "runsvdir $SVDIR" >/dev/null 2>&1; then
  "$PREFIX/bin/service-daemon" start >/dev/null 2>&1
  sleep 2
fi
for svc in sshd tailscaled profile-site; do
  "$PREFIX/bin/sv" up "$svc" >/dev/null 2>&1 || true
done
