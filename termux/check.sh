#!/data/data/com.termux/files/usr/bin/sh
# Idempotent health check / repair for the supervised services on the phone.
# Called by the Server Supervisor Android app via Termux RUN_COMMAND.
PREFIX=/data/data/com.termux/files/usr
export SVDIR=$PREFIX/var/service
export LOGDIR=$PREFIX/var/log
export PATH=$PREFIX/bin:$HOME/bin:$PATH

# Only one check at a time. If a check still runs, skip this one.
LOCK="$HOME/server-supervisor/check.lock"
if command -v flock >/dev/null 2>&1; then
  exec 9>"$LOCK"
  flock -n 9 || exit 0
fi

"$PREFIX/bin/termux-wake-lock" 2>/dev/null

# Start the runit daemon only when its pid is really gone.
RUNSV_PID=""
[ -r "$PREFIX/var/run/service-daemon.pid" ] && RUNSV_PID=$(cat "$PREFIX/var/run/service-daemon.pid" 2>/dev/null)
if [ -z "$RUNSV_PID" ] || ! kill -0 "$RUNSV_PID" 2>/dev/null; then
  "$PREFIX/bin/service-daemon" start >/dev/null 2>&1
  sleep 2
fi

for svc in sshd tailscaled profile-site herdr-server; do
  timeout 5 "$PREFIX/bin/sv" up "$svc" >/dev/null 2>&1 || true
done

# Keep the tailnet SSH mapping pointed at Termux sshd on IPv6 loopback.
# The phonerouter app holds the IPv4 side of port 8022, so a "localhost"
# target lands on the wrong listener and ssh phone-ts resets the connection.
# Wrap the CLI in timeout: it can hang while tailscaled is restarting.
TS_SOCK="$HOME/tailscaled.sock"
TS="$PREFIX/bin/proot -0 $HOME/bin/tailscale --socket=$TS_SOCK"
if [ -S "$TS_SOCK" ]; then
  STATUS=$(timeout 5 $TS serve status --json 2>/dev/null || true)
  if [ -n "$STATUS" ] && ! printf '%s' "$STATUS" | grep -qF '"TCPForward": "[::1]:8022"'; then
    timeout 8 $TS serve --bg --tcp=8022 "tcp://[::1]:8022" >/dev/null 2>&1 || true
  fi
fi
