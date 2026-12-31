#!/system/bin/sh
# Runs as root after the exploit. Reads /data/local/tmp/questlab.conf.
CONF=/data/local/tmp/questlab.conf
[ -f "$CONF" ] && . "$CONF"

if [ "${BLOCK_OTA:-0}" = "1" ]; then
  sh /data/local/tmp/ota-block.sh 2>&1
fi

if [ "${DISABLE_HORIZON:-0}" = "1" ]; then
  pm disable-user --user 0 com.facebook.horizon 2>&1
fi

if [ "${KEEP_AWAKE:-0}" = "1" ]; then
  svc power stayon true 2>&1
  settings put system screen_off_timeout 2147483647 2>/dev/null
fi

echo POST_ROOT_DONE
