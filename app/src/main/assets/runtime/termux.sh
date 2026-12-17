# Invoked by the foreground Shio activity using Termux RUN_COMMAND.
set -eu -o pipefail
case "$1" in
  setup)
    command -v proot-distro >/dev/null || pkg install -y proot-distro >&2
    if ! proot-distro login shio --isolated -- /bin/true >/dev/null 2>&1; then
        proot-distro install debian:trixie --name shio >&2
    fi
    # Keep stdout small so Termux can return the final marker even after a long install.
    proot-distro login shio --isolated -- /bin/bash -c "$2" | tail -n 1
    ;;
  start)
    # A single-use secret arrives via stdin, never in the process argument list.
    read -r ticket
    printf '%s\n' "$ticket" | proot-distro login shio --isolated -- \
      xvfb-run -a -s "-screen 0 960x540x24 -nolisten tcp" python3 -u -c "$2"
    ;;
  *) exit 2 ;;
esac
