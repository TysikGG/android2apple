/* SPDX-License-Identifier: GPL-2.0-only */
/*
 * Concurrent WCN3990 (surya) AWDL controller for NDI vdev + awdlmon0.
 * Included by core/hdd/src/wlan_hdd_main.c.
 */
#ifndef _WLAN_HDD_AWDL_H_
#define _WLAN_HDD_AWDL_H_

#include <linux/moduleparam.h>
#include <linux/etherdevice.h>
#include <linux/rtnetlink.h>
#include "wlan_awdl_api.h"

static DEFINE_MUTEX(hdd_awdl_lock);
static struct hdd_adapter *hdd_awdl_ndi_adapter;
static struct hdd_adapter *hdd_awdl_mon_adapter;
static struct net_device *hdd_awdl_vmon_dev;
static bool hdd_awdl_enabled;
static uint32_t hdd_awdl_freq_mhz = 2437; /* AWDL social channel 6 (2.4 GHz) */
static uint8_t hdd_awdl_mac_addr[ETH_ALEN] = { 0x02, 0x17, 0xf2, 0x60, 0x00, 0x02 };

static int hdd_awdl_vmon_open(struct net_device *dev)
{
	netif_start_queue(dev);
	netif_carrier_on(dev);
	pr_info("AWDL: %s UP (radiotap virtual monitor)\n", dev->name);
	return 0;
}

static int hdd_awdl_vmon_stop(struct net_device *dev)
{
	netif_stop_queue(dev);
	netif_carrier_off(dev);
	pr_info("AWDL: %s DOWN\n", dev->name);
	return 0;
}

static netdev_tx_t hdd_awdl_vmon_xmit(struct sk_buff *skb,
				      struct net_device *dev)
{
	dev->stats.tx_packets++;
	dev->stats.tx_bytes += skb->len;
	return wma_awdl_bridge_xmit(skb, dev);
}

static int hdd_awdl_vmon_set_mac(struct net_device *dev, void *addr)
{
	struct sockaddr *sa = addr;
	uint8_t *new_mac;

	if (!sa)
		return -EINVAL;
	new_mac = (uint8_t *)sa->sa_data;
	if (!is_valid_ether_addr(new_mac))
		return -EADDRNOTAVAIL;
	memcpy(dev->dev_addr, new_mac, ETH_ALEN);
	memcpy(hdd_awdl_mac_addr, new_mac, ETH_ALEN);
	if (hdd_awdl_ndi_adapter)
		wma_awdl_rx_filter_arm(hdd_awdl_ndi_adapter->vdev_id, new_mac,
				       (uint16_t)READ_ONCE(hdd_awdl_freq_mhz));
	pr_info("AWDL: %s set mac=%pM\n", dev->name, new_mac);
	return 0;
}

static const struct net_device_ops hdd_awdl_vmon_ops = {
	.ndo_open = hdd_awdl_vmon_open,
	.ndo_stop = hdd_awdl_vmon_stop,
	.ndo_start_xmit = hdd_awdl_vmon_xmit,
	.ndo_set_mac_address = hdd_awdl_vmon_set_mac,
};

static void hdd_awdl_vmon_setup(struct net_device *dev)
{
	dev->netdev_ops = &hdd_awdl_vmon_ops;
	dev->type = ARPHRD_IEEE80211_RADIOTAP;
	dev->header_ops = NULL;
	dev->hard_header_len = 0;
	dev->addr_len = ETH_ALEN;
	dev->mtu = 4096;
	dev->min_mtu = 64;
	dev->max_mtu = 8192;
	dev->tx_queue_len = 1000;
	dev->flags = IFF_BROADCAST | IFF_MULTICAST;
	dev->priv_flags |= IFF_TX_SKB_SHARING;
	memset(dev->broadcast, 0xff, ETH_ALEN);
}

static uint32_t hdd_awdl_normalize_freq(uint32_t val)
{
	switch (val) {
	case 6:   return 2437;
	case 44:  return 5220;
	case 149: return 5745;
	default:
		if ((val >= 2412 && val <= 2484) ||
		    (val >= 5180 && val <= 5885))
			return val;
		return 0;
	}
}

static uint8_t hdd_awdl_freq_to_chan(uint32_t freq)
{
	if (freq == 2484)
		return 14;
	if (freq >= 2412 && freq <= 2472)
		return (uint8_t)((freq - 2407) / 5);
	if (freq >= 5180 && freq <= 5885)
		return (uint8_t)((freq - 5000) / 5);
	return 6;
}

static netdev_tx_t hdd_awdl_mon_xmit(struct sk_buff *skb,
				     struct net_device *dev)
{
	struct hdd_adapter *adapter = WLAN_HDD_GET_PRIV_PTR(dev);

	if (adapter && (adapter == READ_ONCE(hdd_awdl_mon_adapter) ||
			adapter->device_mode == QDF_MONITOR_MODE)) {
		return wma_awdl_bridge_xmit(skb, dev);
	}

	dev_kfree_skb_any(skb);
	return NETDEV_TX_OK;
}

static int hdd_awdl_mon_set_mac(struct net_device *dev, void *addr)
{
	struct hdd_adapter *adapter = WLAN_HDD_GET_PRIV_PTR(dev);
	struct sockaddr *sa = addr;
	uint8_t *new_mac;

	if (!adapter || !sa)
		return -EINVAL;
	new_mac = (uint8_t *)sa->sa_data;
	if (!is_valid_ether_addr(new_mac))
		return -EADDRNOTAVAIL;

	qdf_mem_copy(adapter->mac_addr.bytes, new_mac, ETH_ALEN);
	qdf_mem_copy(hdd_awdl_mac_addr, new_mac, ETH_ALEN);
	memcpy(dev->dev_addr, new_mac, ETH_ALEN);

	if (adapter == READ_ONCE(hdd_awdl_mon_adapter) &&
	    hdd_awdl_ndi_adapter) {
		wma_awdl_rx_filter_arm(hdd_awdl_ndi_adapter->vdev_id,
				       new_mac,
				       (uint16_t)READ_ONCE(hdd_awdl_freq_mhz));
	}
	pr_info("AWDL: updated %s mac=%pM\n", dev->name, new_mac);
	return 0;
}

static void __maybe_unused hdd_awdl_on_mon_open(struct hdd_adapter *adapter)
{
	uint32_t freq;
	int ret;

	if (!adapter || adapter != READ_ONCE(hdd_awdl_mon_adapter))
		return;

	freq = READ_ONCE(hdd_awdl_freq_mhz);
	if (hdd_awdl_ndi_adapter && hdd_awdl_ndi_adapter->vdev) {
		ret = wma_awdl_bridge_start(hdd_awdl_ndi_adapter->vdev,
					    adapter->dev, (uint16_t)freq);
		if (ret)
			pr_err("AWDL: arm TX bridge failed (%d)\n", ret);
		ret = wma_awdl_rx_filter_arm(hdd_awdl_ndi_adapter->vdev_id,
					     adapter->mac_addr.bytes,
					     (uint16_t)freq);
		if (ret)
			pr_warn("AWDL: rx mac filter arm returned %d\n", ret);
	}
	netif_carrier_on(adapter->dev);
	netif_tx_wake_all_queues(adapter->dev);
	pr_info("AWDL: %s UP on freq=%u MHz mac=%pM\n",
		adapter->dev->name, freq, adapter->mac_addr.bytes);
}

static void __maybe_unused hdd_awdl_on_mon_stop(struct hdd_adapter *adapter)
{
	if (!adapter || adapter != READ_ONCE(hdd_awdl_mon_adapter))
		return;
	wma_awdl_bridge_stop();
	pr_info("AWDL: %s stopped\n", adapter->dev->name);
}

static int hdd_awdl_teardown_locked(struct hdd_context *hdd_ctx)
{
	struct hdd_adapter *ndi = hdd_awdl_ndi_adapter;
	struct net_device *vmon = hdd_awdl_vmon_dev;

	wma_awdl_bridge_stop();

	if (vmon) {
		WRITE_ONCE(hdd_awdl_vmon_dev, NULL);
		unregister_netdev(vmon);
		free_netdev(vmon);
	}

	if (ndi) {
		hdd_awdl_ndi_adapter = NULL;
		hdd_awdl_ndi_destroy(hdd_ctx, ndi);
	}

	hdd_awdl_enabled = false;
	pr_info("AWDL: disabled\n");
	return 0;
}

static int hdd_awdl_setup_locked(struct hdd_context *hdd_ctx)
{
	struct hdd_adapter *ndi = NULL;
	struct net_device *vmon = NULL;
	uint8_t ndi_mac[ETH_ALEN];
	uint32_t freq = READ_ONCE(hdd_awdl_freq_mhz);
	uint8_t ch = hdd_awdl_freq_to_chan(freq);
	int ret;

	if (hdd_awdl_enabled) {
		struct hdd_adapter *mon = hdd_get_adapter(hdd_ctx, QDF_MONITOR_MODE);

		if (mon && mon->dev) {
			netif_carrier_on(mon->dev);
			netif_tx_wake_all_queues(mon->dev);
			pr_info("AWDL: re-armed carrier + TX queue on %s\n",
				mon->dev->name);
		}
		return 0;
	}

	ret = wlan_hdd_validate_context(hdd_ctx);
	if (ret)
		return ret;

	memcpy(ndi_mac, hdd_awdl_mac_addr, ETH_ALEN);
	ndi_mac[0] = (ndi_mac[0] | 0x02) & 0xfe;
	ndi_mac[4] ^= 0x80;

	ret = hdd_awdl_ndi_create(hdd_ctx, "awdlndi0", ndi_mac, ch, &ndi);
	if (ret) {
		pr_err("AWDL: NDI create/start failed (%d)\n", ret);
		return ret;
	}
	hdd_awdl_ndi_adapter = ndi;

	vmon = alloc_netdev(0, "awdlmon0", NET_NAME_UNKNOWN, hdd_awdl_vmon_setup);
	if (vmon) {
		memcpy(vmon->dev_addr, hdd_awdl_mac_addr, ETH_ALEN);
		ret = register_netdev(vmon);
		if (ret) {
			pr_err("AWDL: register_netdev(awdlmon0) failed (%d)\n", ret);
			free_netdev(vmon);
			vmon = NULL;
		} else {
			WRITE_ONCE(hdd_awdl_vmon_dev, vmon);
		}
	}

	if (ndi->vdev) {
		ret = wma_awdl_bridge_start(ndi->vdev, vmon ? vmon : ndi->dev,
					    (uint16_t)freq);
		if (ret)
			pr_warn("AWDL: bridge_start on NDI returned %d\n", ret);
		ret = wma_awdl_rx_filter_arm(ndi->vdev_id, hdd_awdl_mac_addr,
					     (uint16_t)freq);
		if (ret)
			pr_warn("AWDL: rx_filter_arm on NDI returned %d\n", ret);
	}

	hdd_awdl_enabled = true;
	{
		struct hdd_adapter *mon = hdd_get_adapter(hdd_ctx, QDF_MONITOR_MODE);

		if (mon && mon->dev) {
			netif_carrier_on(mon->dev);
			netif_tx_wake_all_queues(mon->dev);
			pr_info("AWDL: enabled carrier + TX queue on %s\n",
				mon->dev->name);
		}
	}
	pr_info("AWDL: ready ndi=%s vmon=%s ndi_vdev=%u freq=%u ch=%u mac=%pM ndi_mac=%pM\n",
		ndi->dev->name, vmon ? vmon->name : "none",
		ndi->vdev_id, freq, ch, hdd_awdl_mac_addr, ndi_mac);
	return 0;
}

static void hdd_awdl_on_driver_exit(struct hdd_context *hdd_ctx)
{
	mutex_lock(&hdd_awdl_lock);
	if (hdd_awdl_enabled || hdd_awdl_mon_adapter || hdd_awdl_ndi_adapter)
		hdd_awdl_teardown_locked(hdd_ctx);
	mutex_unlock(&hdd_awdl_lock);
}

static int hdd_awdl_enable_set(const char *val, const struct kernel_param *kp)
{
	struct hdd_context *hdd_ctx = cds_get_context(QDF_MODULE_ID_HDD);
	bool enable;
	int ret;

	(void)kp;
	ret = kstrtobool(val, &enable);
	if (ret)
		return ret;
	if (!hdd_ctx)
		return -ENODEV;

	mutex_lock(&hdd_awdl_lock);
	ret = enable ? hdd_awdl_setup_locked(hdd_ctx)
		     : hdd_awdl_teardown_locked(hdd_ctx);
	mutex_unlock(&hdd_awdl_lock);
	return ret;
}

static int hdd_awdl_enable_get(char *buf, const struct kernel_param *kp)
{
	(void)kp;
	return scnprintf(buf, 16, "%u\n", READ_ONCE(hdd_awdl_enabled) ? 1 : 0);
}
static const struct kernel_param_ops hdd_awdl_enable_ops = {
	.set = hdd_awdl_enable_set, .get = hdd_awdl_enable_get,
};
module_param_cb(awdl_enable, &hdd_awdl_enable_ops, NULL, 0644);
MODULE_PARM_DESC(awdl_enable, "Enable/disable concurrent AWDL NDI vdev (0/1)");

static int hdd_awdl_freq_set(const char *val, const struct kernel_param *kp)
{
	unsigned int raw;
	uint32_t freq;
	int ret;

	(void)kp;
	ret = kstrtouint(val, 0, &raw);
	if (ret)
		return ret;
	freq = hdd_awdl_normalize_freq(raw);
	if (!freq)
		return -EINVAL;

	mutex_lock(&hdd_awdl_lock);
	WRITE_ONCE(hdd_awdl_freq_mhz, freq);
	wma_awdl_bridge_set_freq((uint16_t)freq);
	if (hdd_awdl_ndi_adapter)
		wma_awdl_rx_filter_arm(hdd_awdl_ndi_adapter->vdev_id,
				       hdd_awdl_mac_addr, (uint16_t)freq);
	mutex_unlock(&hdd_awdl_lock);
	return 0;
}

static int hdd_awdl_freq_get(char *buf, const struct kernel_param *kp)
{
	(void)kp;
	return scnprintf(buf, 32, "%u\n", READ_ONCE(hdd_awdl_freq_mhz));
}
static const struct kernel_param_ops hdd_awdl_freq_ops = {
	.set = hdd_awdl_freq_set, .get = hdd_awdl_freq_get,
};
module_param_cb(awdl_freq, &hdd_awdl_freq_ops, NULL, 0644);
MODULE_PARM_DESC(awdl_freq, "AWDL operating frequency in MHz (or 6/44/149)");

static int hdd_awdl_mac_set(const char *val, const struct kernel_param *kp)
{
	uint8_t mac[ETH_ALEN];
	char tmp[32];

	(void)kp;
	strlcpy(tmp, val, sizeof(tmp));
	if (!mac_pton(strim(tmp), mac) || !is_valid_ether_addr(mac))
		return -EINVAL;

	mutex_lock(&hdd_awdl_lock);
	memcpy(hdd_awdl_mac_addr, mac, ETH_ALEN);
	if (hdd_awdl_ndi_adapter)
		wma_awdl_rx_filter_arm(hdd_awdl_ndi_adapter->vdev_id,
				       mac,
				       (uint16_t)READ_ONCE(hdd_awdl_freq_mhz));
	mutex_unlock(&hdd_awdl_lock);
	return 0;
}

static int hdd_awdl_mac_get(char *buf, const struct kernel_param *kp)
{
	(void)kp;
	return scnprintf(buf, 32, "%pM\n", hdd_awdl_mac_addr);
}
static const struct kernel_param_ops hdd_awdl_mac_ops = {
	.set = hdd_awdl_mac_set, .get = hdd_awdl_mac_get,
};
module_param_cb(awdl_mac, &hdd_awdl_mac_ops, NULL, 0644);
MODULE_PARM_DESC(awdl_mac, "AWDL MAC address");

/* Arm TX bridge + HW RX MAC filter on active QDF_MONITOR_MODE wlan0 (con_mode=4) */
static int hdd_awdl_mon_arm_set(const char *val, const struct kernel_param *kp)
{
	struct hdd_context *hdd_ctx = cds_get_context(QDF_MODULE_ID_HDD);
	struct hdd_adapter *mon;
	bool enable;
	uint32_t freq = READ_ONCE(hdd_awdl_freq_mhz);
	int ret;

	(void)kp;
	ret = kstrtobool(val, &enable);
	if (ret)
		return ret;
	if (!hdd_ctx)
		return -ENODEV;

	mutex_lock(&hdd_awdl_lock);
	if (!enable) {
		wma_awdl_bridge_stop();
		WRITE_ONCE(hdd_awdl_mon_adapter, NULL);
		mutex_unlock(&hdd_awdl_lock);
		pr_info("AWDLMON: disarmed\n");
		return 0;
	}

	mon = hdd_get_adapter(hdd_ctx, QDF_MONITOR_MODE);
	if (!mon || !mon->vdev || !mon->dev) {
		mutex_unlock(&hdd_awdl_lock);
		return -ENODEV;
	}
	WRITE_ONCE(hdd_awdl_mon_adapter, mon);
	netif_carrier_on(mon->dev);
	netif_tx_wake_all_queues(mon->dev);
	ret = wma_awdl_bridge_start(mon->vdev, mon->dev, (uint16_t)freq);
	if (!ret) {
		int fret = wma_awdl_rx_filter_arm(mon->vdev_id,
						  hdd_awdl_mac_addr,
						  (uint16_t)freq);
		pr_info("AWDLMON: armed %s vdev=%u freq=%u mac=%pM rx_flt_rc=%d\n",
			mon->dev->name, mon->vdev_id, freq,
			hdd_awdl_mac_addr, fret);
	}
	mutex_unlock(&hdd_awdl_lock);
	return ret;
}
static const struct kernel_param_ops hdd_awdl_mon_arm_ops = {
	.set = hdd_awdl_mon_arm_set,
};
module_param_cb(awdl_mon_arm, &hdd_awdl_mon_arm_ops, NULL, 0200);
MODULE_PARM_DESC(awdl_mon_arm, "Arm AWDL TX bridge on active monitor interface (con_mode=4)");

/* Write "action", "data", "action_sta", "data_sta", "action_mon", or "data_mon" */
static int hdd_awdl_probe_tx_set(const char *val, const struct kernel_param *kp)
{
	struct hdd_context *hdd_ctx = cds_get_context(QDF_MODULE_ID_HDD);
	struct hdd_adapter *target;
	char tmp[32];
	bool is_data = false;
	int mode = 0; /* 0=ndi, 1=sta, 2=mon */
	uint16_t freq = (uint16_t)READ_ONCE(hdd_awdl_freq_mhz);
	int ret;

	(void)kp;
	if (!hdd_ctx)
		return -ENODEV;
	strlcpy(tmp, val, sizeof(tmp));
	strim(tmp);

	if (!strcmp(tmp, "action")) {
		is_data = false; mode = 0;
	} else if (!strcmp(tmp, "data")) {
		is_data = true; mode = 0;
	} else if (!strcmp(tmp, "action_sta")) {
		is_data = false; mode = 1;
	} else if (!strcmp(tmp, "data_sta")) {
		is_data = true; mode = 1;
	} else if (!strcmp(tmp, "action_mon")) {
		is_data = false; mode = 2;
	} else if (!strcmp(tmp, "data_mon")) {
		is_data = true; mode = 2;
	} else {
		return -EINVAL;
	}

	mutex_lock(&hdd_awdl_lock);
	if (mode == 2)
		target = hdd_get_adapter(hdd_ctx, QDF_MONITOR_MODE);
	else if (mode == 1)
		target = hdd_get_adapter(hdd_ctx, QDF_STA_MODE);
	else
		target = hdd_awdl_ndi_adapter;
	if (!target || !target->vdev) {
		mutex_unlock(&hdd_awdl_lock);
		return -ENODEV;
	}
	ret = wma_awdl_probe_tx(target->vdev,
				mode == 1 ? target->mac_addr.bytes : hdd_awdl_mac_addr,
				freq, is_data);
	mutex_unlock(&hdd_awdl_lock);
	return ret;
}
static const struct kernel_param_ops hdd_awdl_probe_tx_ops = {
	.set = hdd_awdl_probe_tx_set,
};
module_param_cb(awdl_probe_tx, &hdd_awdl_probe_tx_ops, NULL, 0200);
MODULE_PARM_DESC(awdl_probe_tx, "Fire raw AWDL probe frame (action|data|action_sta|data_sta)");

static int hdd_awdl_status_get(char *buf, const struct kernel_param *kp)
{
	char stats[224];
	int ndi_vdev = -1;

	(void)kp;
	wma_awdl_bridge_get_stats(stats, sizeof(stats));
	if (hdd_awdl_ndi_adapter)
		ndi_vdev = hdd_awdl_ndi_adapter->vdev_id;

	return scnprintf(buf, 512,
			 "enabled=%u ndi_vdev=%d freq=%u mac=%pM %s\n",
			 READ_ONCE(hdd_awdl_enabled) ? 1 : 0,
			 ndi_vdev, READ_ONCE(hdd_awdl_freq_mhz),
			 hdd_awdl_mac_addr, stats);
}
static const struct kernel_param_ops hdd_awdl_status_ops = {
	.get = hdd_awdl_status_get,
};
module_param_cb(awdl_status, &hdd_awdl_status_ops, NULL, 0444);
MODULE_PARM_DESC(awdl_status, "Concurrent AWDL runtime status summary");

#endif /* _WLAN_HDD_AWDL_H_ */
