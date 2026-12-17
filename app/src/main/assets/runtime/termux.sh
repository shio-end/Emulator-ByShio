# Invoked by the foreground Shio activity using Termux RUN_COMMAND.
set -eu
case "$1" in
  setup)
    command -v proot-distro >/dev/null || pkg install -y proot-distro
    if ! proot-distro login shio --isolated -- /bin/true >/dev/null 2>&1; then
        proot-distro install debian:trixie --name shio
    fi
    exec proot-distro login shio --isolated -- /bin/bash -c "$2"
    ;;
  start)
    # A single-use secret arrives via stdin, never in the process argument list.
    read -r ticket
    printf '%s\n' "$ticket" | proot-distro login shio --isolated -- \
      xvfb-run -a -s "-screen 0 960x540x24 -nolisten tcp" python3 -u -c "$2"
    ;;
  *) exit 2 ;;
esac
