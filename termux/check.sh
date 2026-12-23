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
for svc in sshd tailscaled profile-site herdr-server; do
  "$PREFIX/bin/sv" up "$svc" >/dev/null 2>&1 || true
done

# Keep the tailnet SSH mapping pointed at Termux sshd on IPv6 loopback.
# The phonerouter app holds the IPv4 side of port 8022, so a "localhost"
# target lands on the wrong listener and ssh phone-ts resets the connection.
TS_SOCK="$HOME/tailscaled.sock"
TS="$PREFIX/bin/proot -0 $HOME/bin/tailscale --socket=$TS_SOCK"
if [ -S "$TS_SOCK" ]; then
  if ! $TS serve status --json 2>/dev/null | grep -qF "\"TCPForward\": \"[::1]:8022\""; then
    $TS serve --bg --tcp=8022 "tcp://[::1]:8022" >/dev/null 2>&1 || true
  fi
fi
