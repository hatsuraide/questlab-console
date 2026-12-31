#!/system/bin/sh
# Runtime OS-update blocks applied after root.
settings put global ota_disable_automatic_update 1
stop update_engine 2>/dev/null
am force-stop com.oculus.updater 2>/dev/null

# Legacy iptables may fail inside the root child because CapBnd lacks
# CAP_NET_ADMIN; keep the attempt but do not fail the post-root step.
iptables -C OUTPUT -m owner --uid-owner 10088 -j REJECT 2>/dev/null || \
  iptables -I OUTPUT -m owner --uid-owner 10088 -j REJECT 2>/dev/null || true
ip6tables -C OUTPUT -m owner --uid-owner 10088 -j REJECT 2>/dev/null || \
  ip6tables -I OUTPUT -m owner --uid-owner 10088 -j REJECT 2>/dev/null || true

echo OTA_BLOCKED
