/* SPDX-License-Identifier: GPL-2.0-only */
/* Cross-TU prototypes for SM7150 (surya / WCN3990) concurrent AWDL support. */
#ifndef _WLAN_AWDL_API_H_
#define _WLAN_AWDL_API_H_

#include <linux/types.h>
#include <linux/netdevice.h>

struct wlan_objmgr_psoc;
struct wlan_objmgr_vdev;
struct hdd_context;
struct hdd_adapter;
struct sk_buff;

/* WMA TX bridge + WMI RX MAC filter (core/wma/src/wma_awdl_bridge.h) */
int wma_awdl_bridge_start(struct wlan_objmgr_vdev *ndi_vdev,
			  struct net_device *mon_dev, uint16_t freq);
int wma_awdl_bridge_set_freq(uint16_t freq);
int wma_awdl_bridge_stop(void);
netdev_tx_t wma_awdl_bridge_xmit(struct sk_buff *skb, struct net_device *dev);
int wma_awdl_rx_filter_arm(uint8_t vdev_id, const uint8_t *mac, uint16_t freq);
int wma_awdl_rx_filter_clear(uint8_t vdev_id);
bool awdl_rx_filter_reply(struct wlan_objmgr_psoc *psoc,
			  uint32_t vdev_id, uint32_t status);
void wma_awdl_bridge_get_stats(char *buf, size_t len);
int wma_awdl_probe_tx(struct wlan_objmgr_vdev *vdev, const uint8_t *src_mac,
		      uint16_t freq, bool is_data);
void wma_awdl_rx_mgmt(const uint8_t *frame, uint32_t len, uint16_t freq,
		      int32_t rssi);
int wma_awdl_set_raw_decap(uint8_t vdev_id, bool enable);

/* NDI lifecycle helpers (core/hdd/src/wlan_hdd_nan_datapath.c) */
int hdd_awdl_ndi_create(struct hdd_context *hdd_ctx, const char *iface_name,
			const uint8_t *mac_addr, uint8_t op_channel,
			struct hdd_adapter **out_adapter);
int hdd_awdl_ndi_destroy(struct hdd_context *hdd_ctx,
			 struct hdd_adapter *adapter);

#endif /* _WLAN_AWDL_API_H_ */
