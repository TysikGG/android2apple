/* SPDX-License-Identifier: GPL-2.0-only */
/*
 * Concurrent WCN3990 (surya) AWDL raw 802.11 TX bridge & RX MAC filter.
 * Ported from Th0rgal/qualcomm-airdrop for qcacld-3.0 (kernel 4.14 / Helium+).
 * Included by core/wma/src/wma_data.c after wma_update_tx_send_params().
 */
#ifndef _WMA_AWDL_BRIDGE_H_
#define _WMA_AWDL_BRIDGE_H_

#include <linux/workqueue.h>
#include <linux/hrtimer.h>
#include <linux/completion.h>
#include <linux/slab.h>
#include <linux/module.h>
#include <linux/moduleparam.h>
#include <linux/ieee80211.h>
#include <linux/etherdevice.h>
#include <linux/netdevice.h>
#include <wlan_p2p_public_struct.h>
#include <wmi_unified_p2p_api.h>

#define AWDL_AGG_QOS_HDR	26u
#define AWDL_AGG_SUB_HDR	14u
#define AWDL_AGG_MAX_MSDU	2304u
#define AWDL_AGG_LLC_LEN	8u
#define AWDL_AGG_HARD_MAX	5u
#define AWDL_AMSDU_OVERHEAD(n)	((n) * (AWDL_AGG_SUB_HDR + 3u))

static unsigned int awdl_rate_mbps = 6;
static unsigned int awdl_attempts = 3;
static unsigned int awdl_tx_capacity = 64;
static unsigned int awdl_phy;		/* 0=OFDM, 2=HT, 3=VHT */
static unsigned int awdl_mcs = 7;	/* MCS index 0..9 */
static unsigned int awdl_nss = 1;	/* 1 or 2 spatial streams */
static unsigned int awdl_bw = 2;	/* BIT(2)=20MHz, BIT(3)=40MHz, BIT(4)=80MHz */
static unsigned int awdl_amsdu;		/* 0=off, 1=single-wrap, 2=multi-MSDU */
static unsigned int awdl_amsdu_max = 5;
static unsigned int awdl_amsdu_bytes = 7935;
static unsigned int awdl_collect_us = 1000;
static bool awdl_home_channel;
static bool awdl_raw_mgmt_tx = true;
static bool awdl_rx_filter_enable = true;

module_param(awdl_rate_mbps, uint, 0644);
MODULE_PARM_DESC(awdl_rate_mbps, "AWDL QoS Data OFDM rate (6..54 Mbps, default 6)");
module_param(awdl_attempts, uint, 0644);
MODULE_PARM_DESC(awdl_attempts, "AWDL unicast WMI TX attempts (1..7, default 3)");
module_param(awdl_tx_capacity, uint, 0644);
MODULE_PARM_DESC(awdl_tx_capacity, "AWDL TX bridge queue capacity");
module_param(awdl_phy, uint, 0644);
MODULE_PARM_DESC(awdl_phy, "AWDL QoS Data PHY override: 0=OFDM, 2=HT, 3=VHT");
module_param(awdl_mcs, uint, 0644);
MODULE_PARM_DESC(awdl_mcs, "AWDL QoS Data MCS index when awdl_phy!=0 (0..9)");
module_param(awdl_nss, uint, 0644);
MODULE_PARM_DESC(awdl_nss, "AWDL QoS Data spatial streams when awdl_phy!=0 (1..2)");
module_param(awdl_bw, uint, 0644);
MODULE_PARM_DESC(awdl_bw, "AWDL QoS Data BW bit: 2=20MHz, 3=40MHz, 4=80MHz");
module_param(awdl_amsdu, uint, 0644);
MODULE_PARM_DESC(awdl_amsdu, "AWDL A-MSDU aggregation: 0=off, 1=single, 2=multi-MSDU");
module_param(awdl_amsdu_max, uint, 0644);
MODULE_PARM_DESC(awdl_amsdu_max, "AWDL A-MSDU max subframes (1..5)");
module_param(awdl_amsdu_bytes, uint, 0644);
MODULE_PARM_DESC(awdl_amsdu_bytes, "AWDL A-MSDU max MPDU bytes (default 7935)");
module_param(awdl_collect_us, uint, 0644);
MODULE_PARM_DESC(awdl_collect_us, "AWDL A-MSDU gather delay in usec (default 1000)");
module_param(awdl_home_channel, bool, 0644);
MODULE_PARM_DESC(awdl_home_channel, "Send AWDL Action frames with chanfreq=0");
module_param(awdl_raw_mgmt_tx, bool, 0644);
MODULE_PARM_DESC(awdl_raw_mgmt_tx, "Set tx_params_valid=true on AWDL mgmt frames");
module_param(awdl_rx_filter_enable, bool, 0644);
MODULE_PARM_DESC(awdl_rx_filter_enable, "Arm WMI RX MAC filter for hardware 802.11 ACK");

static enum rateid awdl_rate_id(void)
{
	switch (READ_ONCE(awdl_rate_mbps)) {
	case 9:  return RATEID_9MBPS;
	case 12: return RATEID_12MBPS;
	case 18: return RATEID_18MBPS;
	case 24: return RATEID_24MBPS;
	case 36: return RATEID_36MBPS;
	case 48: return RATEID_48MBPS;
	case 54: return RATEID_54MBPS;
	default: return RATEID_6MBPS;
	}
}

struct awdl_agg_meta {
	uint8_t  eligible;
	uint8_t  ra[6];
	uint8_t  ta[6];
	uint8_t  qos[2];
	uint16_t msdu_len;
};

static inline unsigned int awdl_agg_pad(unsigned int msdu_len)
{
	return (4u - ((AWDL_AGG_SUB_HDR + msdu_len) & 3u)) & 3u;
}

static inline void awdl_agg_put_subhdr(uint8_t *p, const uint8_t *da,
				       const uint8_t *sa, unsigned int msdu_len)
{
	memcpy(p, da, 6);
	memcpy(p + 6, sa, 6);
	p[12] = (uint8_t)(msdu_len >> 8);
	p[13] = (uint8_t)(msdu_len & 0xff);
}

static inline uint32_t awdl_agg_join(const struct awdl_agg_meta *lead,
				     const struct awdl_agg_meta *cand,
				     unsigned int n_have, uint32_t body_have,
				     unsigned int last_len, unsigned int max_n,
				     uint32_t max_mpdu)
{
	uint32_t body;

	if (!lead->eligible || !cand->eligible || n_have >= max_n ||
	    n_have >= AWDL_AGG_HARD_MAX)
		return 0;
	if (memcmp(cand->ra, lead->ra, 6) || memcmp(cand->ta, lead->ta, 6) ||
	    cand->qos[0] != lead->qos[0] || cand->qos[1] != lead->qos[1])
		return 0;
	body = body_have + awdl_agg_pad(last_len) + AWDL_AGG_SUB_HDR + cand->msdu_len;
	if (AWDL_AGG_QOS_HDR + body > max_mpdu)
		return 0;
	return body;
}

struct awdl_bridge_item {
	struct list_head list;
	struct awdl_agg_meta agg;
	struct sk_buff *skb;
	struct wlan_objmgr_vdev *vdev;
	uint16_t radiotap_len;
	uint16_t freq;
	uint8_t attempts;
	uint64_t enqueued_ns;
};

static DEFINE_SPINLOCK(awdl_bridge_lock);
static DEFINE_MUTEX(awdl_bridge_lifecycle);
static LIST_HEAD(awdl_bridge_queue);
static DECLARE_COMPLETION(awdl_bridge_drain_comp);
static struct workqueue_struct *awdl_bridge_wq;
static struct wlan_objmgr_vdev *awdl_bridge_vdev;
static struct net_device *awdl_bridge_dev;
static uint8_t awdl_bridge_id = WLAN_INVALID_VDEV_ID;
static uint16_t awdl_bridge_freq;
static bool awdl_bridge_accepting;
static bool awdl_bridge_queue_stopped;
static atomic64_t awdl_tx_pending = ATOMIC64_INIT(0);
static atomic64_t awdl_tx_accepted = ATOMIC64_INIT(0);
static atomic64_t awdl_tx_submitted = ATOMIC64_INIT(0);
static atomic64_t awdl_tx_completed = ATOMIC64_INIT(0);
static atomic64_t awdl_tx_dropped = ATOMIC64_INIT(0);
static atomic64_t awdl_tx_amsdu_frames = ATOMIC64_INIT(0);
static atomic64_t awdl_tx_last_status = ATOMIC64_INIT(-1);
static atomic64_t awdl_rx_mgmt_ok = ATOMIC64_INIT(0);
static atomic64_t awdl_rx_mgmt_all = ATOMIC64_INIT(0);

static void awdl_bridge_worker(struct work_struct *work);
static DECLARE_WORK(awdl_bridge_work, awdl_bridge_worker);
static struct hrtimer awdl_collect_timer;

static enum hrtimer_restart awdl_collect_timer_cb(struct hrtimer *timer)
{
	unsigned long flags;

	(void)timer;
	spin_lock_irqsave(&awdl_bridge_lock, flags);
	if (awdl_bridge_wq && awdl_bridge_accepting)
		queue_work(awdl_bridge_wq, &awdl_bridge_work);
	spin_unlock_irqrestore(&awdl_bridge_lock, flags);
	return HRTIMER_NORESTART;
}

static void awdl_flow_maybe_wake_locked(void)
{
	unsigned int cap = max(READ_ONCE(awdl_tx_capacity), 4u);

	if (awdl_bridge_queue_stopped && awdl_bridge_dev &&
	    atomic64_read(&awdl_tx_pending) < (cap / 2u)) {
		awdl_bridge_queue_stopped = false;
		netif_tx_wake_all_queues(awdl_bridge_dev);
	}
}

static void awdl_bridge_done(void)
{
	unsigned long flags;

	spin_lock_irqsave(&awdl_bridge_lock, flags);
	if (atomic64_dec_and_test(&awdl_tx_pending))
		complete(&awdl_bridge_drain_comp);
	awdl_flow_maybe_wake_locked();
	spin_unlock_irqrestore(&awdl_bridge_lock, flags);
}

static QDF_STATUS awdl_bridge_complete(void *ctx, qdf_nbuf_t buf,
				       uint32_t status, void *tx_compl_params)
{
	(void)ctx;
	(void)tx_compl_params;
	atomic64_set(&awdl_tx_last_status, (long long)status);
	atomic64_inc(&awdl_tx_completed);
	pr_info_ratelimited("AWDLTX: comp status=%u (total=%lld)\n",
			    status, (long long)atomic64_read(&awdl_tx_completed));
	if (buf)
		cds_packet_free(buf);
	awdl_bridge_done();
	return QDF_STATUS_SUCCESS;
}

static struct wlan_objmgr_peer *awdl_get_ndi_self_peer(tp_wma_handle wma,
						       struct wlan_objmgr_vdev *vdev)
{
	struct wlan_objmgr_peer *peer;
	uint8_t pdev_id = wlan_objmgr_pdev_get_pdev_id(wma->pdev);

	peer = wlan_objmgr_get_peer(wma->psoc, pdev_id,
				    wlan_vdev_mlme_get_macaddr(vdev),
				    WLAN_MGMT_NB_ID);
	if (peer && wlan_peer_get_vdev(peer) == vdev)
		return peer;
	if (peer)
		wlan_objmgr_peer_release_ref(peer, WLAN_MGMT_NB_ID);

	peer = wlan_vdev_get_selfpeer(vdev);
	if (peer && QDF_IS_STATUS_SUCCESS(
		wlan_objmgr_peer_try_get_ref(peer, WLAN_MGMT_NB_ID)))
		return peer;

	peer = wlan_vdev_get_bsspeer(vdev);
	if (peer && QDF_IS_STATUS_SUCCESS(
		wlan_objmgr_peer_try_get_ref(peer, WLAN_MGMT_NB_ID)))
		return peer;

	return NULL;
}

static QDF_STATUS awdl_submit_raw_frame(tp_wma_handle wma,
					struct wlan_objmgr_vdev *vdev,
					const uint8_t *frame, unsigned int len,
					uint16_t freq, uint8_t attempts,
					mgmt_ota_comp_cb comp_cb)
{
	struct wlan_objmgr_peer *peer;
	struct wmi_mgmt_params mgmt;
	qdf_nbuf_t buf;
	uint8_t *data;
	uint8_t id;
	QDF_STATUS status;

	if (!wma || !vdev || !frame || len < 24)
		return QDF_STATUS_E_INVAL;
	id = wlan_vdev_get_id(vdev);
	if (id >= wma->max_bssid ||
	    !wmi_service_enabled(wma->wmi_handle, wmi_service_mgmt_tx_wmi))
		return QDF_STATUS_E_NOSUPPORT;

	status = cds_packet_alloc(len, (void **)&data, (void **)&buf);
	if (QDF_IS_STATUS_ERROR(status))
		return status;
	memcpy(data, frame, len);

	peer = awdl_get_ndi_self_peer(wma, vdev);
	if (!peer) {
		pr_err_ratelimited("AWDLTX: no self-peer for vdev=%u\n", id);
		cds_packet_free(buf);
		return QDF_STATUS_E_NOENT;
	}

	qdf_mem_zero(&mgmt, sizeof(mgmt));
	mgmt.tx_frame = buf;
	mgmt.frm_len = len;
	mgmt.vdev_id = id;
	mgmt.pdata = data;
	mgmt.chanfreq = READ_ONCE(awdl_home_channel) ? 0 :
		((data[0] == 0xd0 || data[0] == 0xe0) ? freq : 0);

	if (data[0] == 0x88 && data[1] == 0x00) {
		unsigned int phy = READ_ONCE(awdl_phy);
		unsigned int bw = READ_ONCE(awdl_bw);

		if (bw < 2 || bw > 4)
			bw = 2;
		mgmt.tx_params_valid = true;
		wma_update_tx_send_params(&mgmt.tx_param, awdl_rate_id());
		mgmt.tx_param.frame_type = WMA_TX_SEND_DATA_TYPE;
		mgmt.tx_param.retry_limit = attempts;
		mgmt.tx_param.bw_mask = BIT(bw);
		if (phy) {
			unsigned int mcs = READ_ONCE(awdl_mcs);

			if (mcs > 9)
				mcs = 7;
			mgmt.tx_param.preamble_type = BIT(phy);
			mgmt.tx_param.mcs_mask = BIT(mcs);
			mgmt.tx_param.nss_mask =
				BIT(READ_ONCE(awdl_nss) == 2 ? 1 : 0);
		}
	} else if (READ_ONCE(awdl_raw_mgmt_tx)) {
		mgmt.tx_params_valid = true;
		wma_update_tx_send_params(&mgmt.tx_param, RATEID_6MBPS);
	}

	mgmt.qdf_ctx = cds_get_context(QDF_MODULE_ID_QDF_DEVICE);
	mgmt.use_6mbps = freq > 3000;
	mgmt.tx_type = GENERIC_NODOWLOAD_ACK_COMP_INDEX;

	status = wlan_mgmt_txrx_mgmt_frame_tx(peer, wma->mac_context, buf,
					      NULL, comp_cb,
					      WLAN_UMAC_COMP_MLME, &mgmt);
	wlan_objmgr_peer_release_ref(peer, WLAN_MGMT_NB_ID);
	if (QDF_IS_STATUS_ERROR(status)) {
		pr_err_ratelimited("AWDLTX: submit fail vdev=%u fc=%02x%02x status=%d\n",
				   id, data[1], data[0], status);
		cds_packet_free(buf);
		return status;
	}
	return QDF_STATUS_SUCCESS;
}

static unsigned int awdl_agg_gather(struct awdl_bridge_item *lead,
				    struct awdl_bridge_item **fol)
{
	unsigned long flags;
	unsigned int max_n = min(max(READ_ONCE(awdl_amsdu_max), 1u), AWDL_AGG_HARD_MAX);
	uint32_t max_bytes = max(READ_ONCE(awdl_amsdu_bytes), 2400u);
	unsigned int have = 1, last_len = lead->agg.msdu_len, nfol = 0;
	uint32_t body = AWDL_AGG_SUB_HDR + lead->agg.msdu_len;

	if (!lead->agg.eligible || max_n < 2)
		return 0;

	spin_lock_irqsave(&awdl_bridge_lock, flags);
	while (!list_empty(&awdl_bridge_queue) && have < max_n) {
		struct awdl_bridge_item *cand =
			list_first_entry(&awdl_bridge_queue, struct awdl_bridge_item, list);
		uint32_t next;

		if (cand->vdev != lead->vdev)
			break;
		next = awdl_agg_join(&lead->agg, &cand->agg, have, body, last_len,
				     max_n, max_bytes);
		if (!next)
			break;
		list_del(&cand->list);
		fol[nfol++] = cand;
		body = next;
		last_len = cand->agg.msdu_len;
		have++;
	}
	spin_unlock_irqrestore(&awdl_bridge_lock, flags);
	return nfol;
}

static unsigned int awdl_agg_build(uint8_t *dst, struct awdl_bridge_item *lead,
				   struct awdl_bridge_item **fol, unsigned int nfol)
{
	unsigned int i, pos = AWDL_AGG_QOS_HDR;

	if (skb_copy_bits(lead->skb, lead->radiotap_len, dst, AWDL_AGG_QOS_HDR))
		return 0;
	dst[24] |= 0x80; /* QoS Control: A-MSDU Present */

	for (i = 0; i <= nfol; i++) {
		struct awdl_bridge_item *it = (i == 0) ? lead : fol[i - 1];
		unsigned int mlen = it->agg.msdu_len;

		awdl_agg_put_subhdr(dst + pos, it->agg.ra, it->agg.ta, mlen);
		pos += AWDL_AGG_SUB_HDR;
		if (skb_copy_bits(it->skb, it->radiotap_len + AWDL_AGG_QOS_HDR,
				  dst + pos, mlen))
			return 0;
		pos += mlen;
		if (i < nfol) {
			unsigned int pad = awdl_agg_pad(mlen);

			if (pad) {
				memset(dst + pos, 0, pad);
				pos += pad;
			}
		}
	}
	return pos;
}

static void awdl_agg_settle(struct awdl_bridge_item **fol, unsigned int nfol, bool ok)
{
	unsigned int i;

	for (i = 0; i < nfol; i++) {
		if (ok) {
			consume_skb(fol[i]->skb);
			atomic64_inc(&awdl_tx_completed);
		} else {
			dev_kfree_skb_any(fol[i]->skb);
			atomic64_inc(&awdl_tx_dropped);
		}
		wlan_objmgr_vdev_release_ref(fol[i]->vdev, WLAN_MGMT_NB_ID);
		kfree(fol[i]);
		awdl_bridge_done();
	}
}

static u64 awdl_collect_delay_locked(struct awdl_bridge_item *lead)
{
	unsigned int collect_us = READ_ONCE(awdl_collect_us);
	unsigned int goal = min(max(READ_ONCE(awdl_amsdu_max), 1u), AWDL_AGG_HARD_MAX);
	uint32_t max_bytes = max(READ_ONCE(awdl_amsdu_bytes), 2400u);
	unsigned int have = 1, last_len = lead->agg.msdu_len;
	uint32_t body = AWDL_AGG_SUB_HDR + lead->agg.msdu_len;
	struct awdl_bridge_item *it;
	u64 elapsed_ns, budget_ns;

	if (READ_ONCE(awdl_amsdu) != 2 || !lead->agg.eligible ||
	    !collect_us || goal < 2 || !awdl_bridge_accepting)
		return 0;

	budget_ns = (u64)collect_us * 1000ULL;
	elapsed_ns = ktime_get_ns() - lead->enqueued_ns;
	if (elapsed_ns >= budget_ns)
		return 0;

	list_for_each_entry(it, &awdl_bridge_queue, list) {
		uint32_t next;

		if (it == lead)
			continue;
		if (it->vdev != lead->vdev)
			return 0;
		next = awdl_agg_join(&lead->agg, &it->agg, have, body, last_len,
				     goal, max_bytes);
		if (!next)
			return 0;
		body = next;
		last_len = it->agg.msdu_len;
		if (++have >= goal)
			return 0;
	}
	return budget_ns - elapsed_ns;
}

static void awdl_bridge_worker(struct work_struct *work)
{
	struct awdl_bridge_item *item;
	struct awdl_bridge_item *fol[AWDL_AGG_HARD_MAX];
	tp_wma_handle wma;
	unsigned long flags;
	unsigned int len, nfol;
	uint8_t *tmp;
	uint8_t id;
	QDF_STATUS status;
	bool accepting;
	u64 delay_ns;

	(void)work;
	for (;;) {
		nfol = 0;
		spin_lock_irqsave(&awdl_bridge_lock, flags);
		if (list_empty(&awdl_bridge_queue)) {
			spin_unlock_irqrestore(&awdl_bridge_lock, flags);
			return;
		}
		item = list_first_entry(&awdl_bridge_queue,
					struct awdl_bridge_item, list);
		delay_ns = awdl_collect_delay_locked(item);
		if (delay_ns) {
			hrtimer_start(&awdl_collect_timer,
				      ns_to_ktime(delay_ns), HRTIMER_MODE_REL);
			spin_unlock_irqrestore(&awdl_bridge_lock, flags);
			return;
		}
		list_del(&item->list);
		accepting = awdl_bridge_accepting;
		spin_unlock_irqrestore(&awdl_bridge_lock, flags);

		wma = cds_get_context(QDF_MODULE_ID_WMA);
		id = wlan_vdev_get_id(item->vdev);
		if (!accepting || !wma || id >= wma->max_bssid ||
		    wma->interfaces[id].vdev != item->vdev ||
		    cds_is_driver_recovering())
			goto drop;

		if (READ_ONCE(awdl_amsdu) == 2 && item->agg.eligible)
			nfol = awdl_agg_gather(item, fol);

		if (nfol) {
			unsigned int i, tot = AWDL_AGG_QOS_HDR;

			for (i = 0; i <= nfol; i++) {
				struct awdl_bridge_item *it = (i == 0) ? item : fol[i - 1];

				tot += AWDL_AGG_SUB_HDR + it->agg.msdu_len;
				if (i < nfol)
					tot += awdl_agg_pad(it->agg.msdu_len);
			}
			len = tot;
		} else {
			len = item->skb->len - item->radiotap_len;
		}

		tmp = kmalloc(len + AWDL_AMSDU_OVERHEAD(AWDL_AGG_HARD_MAX), GFP_KERNEL);
		if (!tmp)
			goto drop;

		if (nfol) {
			len = awdl_agg_build(tmp, item, fol, nfol);
			if (!len) {
				kfree(tmp);
				goto drop;
			}
		} else if (skb_copy_bits(item->skb, item->radiotap_len, tmp, len)) {
			kfree(tmp);
			goto drop;
		}

		/* Single-subframe A-MSDU wrap mode (awdl_amsdu == 1) */
		if (!nfol && READ_ONCE(awdl_amsdu) == 1 &&
		    tmp[0] == 0x88 && tmp[1] == 0x00 && len > AWDL_AGG_QOS_HDR) {
			uint16_t plen = len - AWDL_AGG_QOS_HDR;

			if (plen <= AWDL_AGG_MAX_MSDU &&
			    len + AWDL_AGG_SUB_HDR <= READ_ONCE(awdl_amsdu_bytes)) {
				memmove(tmp + AWDL_AGG_QOS_HDR + AWDL_AGG_SUB_HDR,
					tmp + AWDL_AGG_QOS_HDR, plen);
				awdl_agg_put_subhdr(tmp + AWDL_AGG_QOS_HDR,
						    tmp + 4, tmp + 10, plen);
				tmp[24] |= 0x80;
				len += AWDL_AGG_SUB_HDR;
			}
		}

		status = awdl_submit_raw_frame(wma, item->vdev, tmp, len,
					       item->freq, item->attempts,
					       awdl_bridge_complete);
		kfree(tmp);
		if (QDF_IS_STATUS_ERROR(status))
			goto drop;

		if (nfol) {
			atomic64_inc(&awdl_tx_amsdu_frames);
			awdl_agg_settle(fol, nfol, true);
		}
		atomic64_inc(&awdl_tx_submitted);
		consume_skb(item->skb);
		wlan_objmgr_vdev_release_ref(item->vdev, WLAN_MGMT_NB_ID);
		kfree(item);
		continue;
drop:
		if (nfol)
			awdl_agg_settle(fol, nfol, false);
		atomic64_inc(&awdl_tx_dropped);
		dev_kfree_skb_any(item->skb);
		wlan_objmgr_vdev_release_ref(item->vdev, WLAN_MGMT_NB_ID);
		kfree(item);
		awdl_bridge_done();
	}
}

/*
 * Direct WCN3990 firmware feasibility probe (callable from sysfs awdl_probe_tx).
 */
int wma_awdl_probe_tx(struct wlan_objmgr_vdev *vdev, const uint8_t *src_mac,
		      uint16_t freq, bool is_data)
{
	static const uint8_t bcast[6] = { 0xff, 0xff, 0xff, 0xff, 0xff, 0xff };
	static const uint8_t awdl_bssid[6] = { 0x00, 0x25, 0x00, 0xff, 0x94, 0x73 };
	static const uint8_t llc_awdl[8] = { 0xaa, 0xaa, 0x03, 0x00, 0x17, 0xf2, 0x08, 0x00 };
	tp_wma_handle wma = cds_get_context(QDF_MODULE_ID_WMA);
	uint8_t frame[128];
	unsigned int len;
	QDF_STATUS status;

	if (!wma || !vdev || !src_mac)
		return -ENODEV;

	memset(frame, 0, sizeof(frame));
	if (is_data) {
		frame[0] = 0x88;
		frame[1] = 0x00;
		memcpy(frame + 4, bcast, 6);
		memcpy(frame + 10, src_mac, 6);
		memcpy(frame + 16, awdl_bssid, 6);
		memcpy(frame + 26, llc_awdl, 8);
		frame[34] = 0x03; frame[35] = 0x04;
		frame[40] = 0x86; frame[41] = 0xdd;
		/* Minimal IPv6 header (40B) + payload */
		frame[42] = 0x60;
		frame[47] = 16; /* payload len */
		frame[48] = 59; /* no next header */
		frame[49] = 64; /* hop limit */
		frame[50] = 0xfe; frame[51] = 0x80; frame[65] = 1;
		frame[66] = 0xff; frame[67] = 0x02; frame[81] = 1;
		memcpy(frame + 82, "SURYA-AWDL-PROBE", 16);
		len = 98;
	} else {
		frame[0] = 0xd0;
		frame[1] = 0x00;
		memcpy(frame + 4, bcast, 6);
		memcpy(frame + 10, src_mac, 6);
		memcpy(frame + 16, awdl_bssid, 6);
		/* Vendor-specific Action: category=127, OUI=00:17:f2, AWDL PSF header */
		frame[24] = 127;
		frame[25] = 0x00; frame[26] = 0x17; frame[27] = 0xf2;
		frame[28] = 8; frame[29] = 0x10;
		/* TLV 21: version 1.0 (0x10, 0x08) */
		frame[40] = 21; frame[41] = 2; frame[42] = 0;
		frame[43] = 0x10; frame[44] = 0x08;
		len = 45;
	}

	atomic64_inc(&awdl_tx_pending);
	atomic64_inc(&awdl_tx_accepted);
	status = awdl_submit_raw_frame(wma, vdev, frame, len, freq, 3,
				       awdl_bridge_complete);
	if (QDF_IS_STATUS_ERROR(status)) {
		atomic64_inc(&awdl_tx_dropped);
		awdl_bridge_done();
		return -EIO;
	}
	atomic64_inc(&awdl_tx_submitted);
	pr_info("AWDLPROBE: queued %s vdev=%u freq=%u len=%u\n",
		is_data ? "QoS-DATA(0x0088)" : "ACTION(00:17:f2)",
		wlan_vdev_get_id(vdev), freq, len);
	return 0;
}

/*
 * Hardware 802.11 ACK via native WMI_VDEV_ADD_MAC_ADDR_TO_RX_FILTER_CMDID.
 */
static DEFINE_SPINLOCK(awdl_rx_filter_lock);
static DECLARE_COMPLETION(awdl_rx_filter_comp);
static struct wlan_objmgr_psoc *awdl_rx_filter_psoc;
static uint8_t awdl_rx_filter_vdev_id = WLAN_INVALID_VDEV_ID;
static uint16_t awdl_rx_filter_freq;
static uint8_t awdl_rx_filter_mac[ETH_ALEN];
static bool awdl_rx_filter_armed;
static bool awdl_rx_filter_pending;
static bool awdl_rx_filter_active;
static int awdl_rx_filter_reply_status = -1;

bool awdl_rx_filter_reply(struct wlan_objmgr_psoc *psoc,
			  uint32_t vdev_id, uint32_t status)
{
	unsigned long flags;
	bool owned;

	spin_lock_irqsave(&awdl_rx_filter_lock, flags);
	owned = awdl_rx_filter_pending && psoc == awdl_rx_filter_psoc &&
		vdev_id == awdl_rx_filter_vdev_id;
	if (owned) {
		awdl_rx_filter_reply_status = (int)status;
		awdl_rx_filter_pending = false;
	}
	spin_unlock_irqrestore(&awdl_rx_filter_lock, flags);
	if (owned) {
		pr_info("AWDLRXFILTER: reply vdev=%u status=%u\n", vdev_id, status);
		complete(&awdl_rx_filter_comp);
	}
	return owned;
}

int wma_awdl_rx_filter_clear(uint8_t vdev_id)
{
	struct p2p_set_mac_filter param;
	tp_wma_handle wma = cds_get_context(QDF_MODULE_ID_WMA);
	QDF_STATUS status;
	unsigned long flags;
	uint16_t freq;
	uint8_t mac[ETH_ALEN];
	bool armed;

	spin_lock_irqsave(&awdl_rx_filter_lock, flags);
	armed = awdl_rx_filter_armed && (vdev_id == awdl_rx_filter_vdev_id);
	freq = awdl_rx_filter_freq;
	memcpy(mac, awdl_rx_filter_mac, ETH_ALEN);
	if (armed) {
		awdl_rx_filter_armed = false;
		awdl_rx_filter_active = false;
		awdl_rx_filter_pending = false;
	}
	spin_unlock_irqrestore(&awdl_rx_filter_lock, flags);

	if (!armed || !wma || !wma->wmi_handle)
		return 0;

	memset(&param, 0, sizeof(param));
	param.vdev_id = vdev_id;
	param.freq = freq;
	qdf_mem_copy(param.mac, mac, ETH_ALEN);
	param.set = false;
	status = wmi_send_set_mac_addr_rx_filter_cmd(wma->wmi_handle, &param);
	pr_info("AWDLRXFILTER: clear vdev=%u freq=%u mac=%pM status=%u\n",
		vdev_id, freq, mac, status);
	return QDF_IS_STATUS_ERROR(status) ? -EIO : 0;
}

int wma_awdl_rx_filter_arm(uint8_t vdev_id, const uint8_t *mac, uint16_t freq)
{
	struct p2p_set_mac_filter param;
	tp_wma_handle wma = cds_get_context(QDF_MODULE_ID_WMA);
	QDF_STATUS status;
	unsigned long flags;
	int reply, rc;

	if (!READ_ONCE(awdl_rx_filter_enable))
		return 0;
	if (!wma || !wma->wmi_handle || vdev_id >= wma->max_bssid ||
	    !mac || !is_valid_ether_addr(mac) || !freq)
		return -EINVAL;

	wma_awdl_rx_filter_clear(vdev_id);

	memset(&param, 0, sizeof(param));
	param.vdev_id = vdev_id;
	param.freq = freq;
	qdf_mem_copy(param.mac, mac, ETH_ALEN);
	param.set = true;

	spin_lock_irqsave(&awdl_rx_filter_lock, flags);
	init_completion(&awdl_rx_filter_comp);
	awdl_rx_filter_psoc = wma->psoc;
	awdl_rx_filter_vdev_id = vdev_id;
	awdl_rx_filter_freq = freq;
	memcpy(awdl_rx_filter_mac, mac, ETH_ALEN);
	awdl_rx_filter_armed = true;
	awdl_rx_filter_pending = true;
	awdl_rx_filter_active = false;
	awdl_rx_filter_reply_status = -1;
	spin_unlock_irqrestore(&awdl_rx_filter_lock, flags);

	status = wmi_send_set_mac_addr_rx_filter_cmd(wma->wmi_handle, &param);
	pr_info("AWDLRXFILTER: set vdev=%u freq=%u mac=%pM status=%u\n",
		vdev_id, freq, mac, status);
	if (QDF_IS_STATUS_ERROR(status)) {
		spin_lock_irqsave(&awdl_rx_filter_lock, flags);
		awdl_rx_filter_armed = false;
		awdl_rx_filter_pending = false;
		spin_unlock_irqrestore(&awdl_rx_filter_lock, flags);
		return -EIO;
	}

	if (!wait_for_completion_timeout(&awdl_rx_filter_comp,
					 msecs_to_jiffies(2000))) {
		spin_lock_irqsave(&awdl_rx_filter_lock, flags);
		awdl_rx_filter_pending = false;
		spin_unlock_irqrestore(&awdl_rx_filter_lock, flags);
		pr_warn("AWDLRXFILTER: timeout vdev=%u freq=%u\n", vdev_id, freq);
		return -ETIMEDOUT;
	}

	spin_lock_irqsave(&awdl_rx_filter_lock, flags);
	reply = awdl_rx_filter_reply_status;
	rc = (reply == 1) ? 0 : (reply == 0 ? -ECANCELED : -EPROTO);
	awdl_rx_filter_active = (rc == 0);
	if (rc)
		awdl_rx_filter_armed = false;
	spin_unlock_irqrestore(&awdl_rx_filter_lock, flags);
	return rc;
}

int wma_awdl_bridge_start(struct wlan_objmgr_vdev *ndi_vdev,
			  struct net_device *mon_dev, uint16_t freq)
{
	struct workqueue_struct *wq;
	tp_wma_handle wma = cds_get_context(QDF_MODULE_ID_WMA);
	uint8_t id;
	unsigned long flags;

	if (!wma || !ndi_vdev || !freq)
		return -EINVAL;
	id = wlan_vdev_get_id(ndi_vdev);
	if (id >= wma->max_bssid ||
	    !wmi_service_enabled(wma->wmi_handle, wmi_service_mgmt_tx_wmi))
		return -EOPNOTSUPP;

	mutex_lock(&awdl_bridge_lifecycle);
	if (awdl_bridge_wq) {
		spin_lock_irqsave(&awdl_bridge_lock, flags);
		awdl_bridge_freq = freq;
		awdl_bridge_dev = mon_dev;
		awdl_bridge_accepting = true;
		spin_unlock_irqrestore(&awdl_bridge_lock, flags);
		mutex_unlock(&awdl_bridge_lifecycle);
		return 0;
	}

	wq = alloc_ordered_workqueue("awdl_tx_bridge", WQ_MEM_RECLAIM);
	if (!wq) {
		mutex_unlock(&awdl_bridge_lifecycle);
		return -ENOMEM;
	}

	spin_lock_irqsave(&awdl_bridge_lock, flags);
	init_completion(&awdl_bridge_drain_comp);
	hrtimer_init(&awdl_collect_timer, CLOCK_MONOTONIC, HRTIMER_MODE_REL);
	awdl_collect_timer.function = awdl_collect_timer_cb;
	awdl_bridge_wq = wq;
	awdl_bridge_vdev = ndi_vdev;
	awdl_bridge_dev = mon_dev;
	awdl_bridge_id = id;
	awdl_bridge_freq = freq;
	awdl_bridge_queue_stopped = false;
	awdl_bridge_accepting = true;
	spin_unlock_irqrestore(&awdl_bridge_lock, flags);

	pr_info("AWDLBRIDGE: started vdev=%u type=%u freq=%u\n",
		id, wma->interfaces[id].type, freq);
	mutex_unlock(&awdl_bridge_lifecycle);
	return 0;
}

int wma_awdl_bridge_set_freq(uint16_t freq)
{
	unsigned long flags;

	if (!freq)
		return -EINVAL;
	spin_lock_irqsave(&awdl_bridge_lock, flags);
	awdl_bridge_freq = freq;
	spin_unlock_irqrestore(&awdl_bridge_lock, flags);
	return 0;
}

int wma_awdl_bridge_stop(void)
{
	struct workqueue_struct *wq;
	unsigned long flags;
	uint8_t id;
	bool need_wait;

	mutex_lock(&awdl_bridge_lifecycle);
	spin_lock_irqsave(&awdl_bridge_lock, flags);
	wq = awdl_bridge_wq;
	id = awdl_bridge_id;
	if (!wq) {
		spin_unlock_irqrestore(&awdl_bridge_lock, flags);
		mutex_unlock(&awdl_bridge_lifecycle);
		return 0;
	}
	awdl_bridge_accepting = false;
	need_wait = atomic64_read(&awdl_tx_pending) > 0;
	if (need_wait)
		reinit_completion(&awdl_bridge_drain_comp);
	spin_unlock_irqrestore(&awdl_bridge_lock, flags);

	hrtimer_cancel(&awdl_collect_timer);
	queue_work(wq, &awdl_bridge_work);
	flush_workqueue(wq);

	if (need_wait && atomic64_read(&awdl_tx_pending) > 0)
		wait_for_completion_timeout(&awdl_bridge_drain_comp,
					    msecs_to_jiffies(2000));

	wma_awdl_rx_filter_clear(id);

	spin_lock_irqsave(&awdl_bridge_lock, flags);
	awdl_bridge_wq = NULL;
	awdl_bridge_vdev = NULL;
	awdl_bridge_dev = NULL;
	awdl_bridge_id = WLAN_INVALID_VDEV_ID;
	awdl_bridge_freq = 0;
	awdl_bridge_queue_stopped = false;
	spin_unlock_irqrestore(&awdl_bridge_lock, flags);

	destroy_workqueue(wq);
	mutex_unlock(&awdl_bridge_lifecycle);
	return 0;
}

netdev_tx_t wma_awdl_bridge_xmit(struct sk_buff *skb, struct net_device *dev)
{
	static const uint8_t awdl_llc[AWDL_AGG_LLC_LEN] = {
		0xaa, 0xaa, 0x03, 0x00, 0x17, 0xf2, 0x08, 0x00
	};
	struct awdl_bridge_item *item;
	struct wlan_objmgr_vdev *vdev;
	uint8_t rt[8], hdr[AWDL_AGG_QOS_HDR], llc[AWDL_AGG_LLC_LEN];
	uint16_t rtlen, fc;
	unsigned int len, cap;
	unsigned long flags;
	bool is_unicast = false;

	if (!skb || skb->len < 8 || skb_copy_bits(skb, 0, rt, sizeof(rt)))
		goto drop_skb;

	rtlen = rt[2] | ((uint16_t)rt[3] << 8);
	if (rt[0] != 0 || rtlen < 8 || rtlen + 24 > skb->len)
		goto drop_skb;

	len = skb->len - rtlen;
	if (len < 24 || len > AWDL_AGG_MAX_MSDU + AWDL_AGG_QOS_HDR)
		goto drop_skb;

	if (skb_copy_bits(skb, rtlen, hdr, min_t(unsigned int, len, sizeof(hdr))))
		goto drop_skb;

	fc = hdr[0] | ((uint16_t)hdr[1] << 8);
	if (fc == 0x0088) {
		if (len < AWDL_AGG_QOS_HDR + AWDL_AGG_LLC_LEN + 8 ||
		    skb_copy_bits(skb, rtlen + AWDL_AGG_QOS_HDR, llc, sizeof(llc)) ||
		    memcmp(llc, awdl_llc, sizeof(llc)))
			goto drop_skb;
		is_unicast = !(hdr[4] & 1u);
	} else if (fc == IEEE80211_STYPE_PROBE_REQ ||
		   fc == IEEE80211_STYPE_ACTION ||
		   fc == 0x00e0) {
		if ((fc == IEEE80211_STYPE_ACTION || fc == 0x00e0) && len < 25)
			goto drop_skb;
	} else {
		goto drop_skb;
	}

	cap = max(READ_ONCE(awdl_tx_capacity), 4u);
	spin_lock_irqsave(&awdl_bridge_lock, flags);
	if (!awdl_bridge_accepting || !awdl_bridge_wq || !awdl_bridge_vdev) {
		spin_unlock_irqrestore(&awdl_bridge_lock, flags);
		goto drop_skb;
	}
	if (atomic64_read(&awdl_tx_pending) >= cap) {
		if (!awdl_bridge_queue_stopped && dev) {
			awdl_bridge_queue_stopped = true;
			netif_tx_stop_all_queues(dev);
		}
		spin_unlock_irqrestore(&awdl_bridge_lock, flags);
		return NETDEV_TX_BUSY;
	}
	vdev = awdl_bridge_vdev;
	if (QDF_IS_STATUS_ERROR(
		wlan_objmgr_vdev_try_get_ref(vdev, WLAN_MGMT_NB_ID))) {
		spin_unlock_irqrestore(&awdl_bridge_lock, flags);
		goto drop_skb;
	}
	spin_unlock_irqrestore(&awdl_bridge_lock, flags);

	item = kzalloc(sizeof(*item), GFP_ATOMIC);
	if (!item) {
		wlan_objmgr_vdev_release_ref(vdev, WLAN_MGMT_NB_ID);
		goto drop_skb;
	}
	item->skb = skb;
	item->vdev = vdev;
	item->radiotap_len = rtlen;
	item->attempts = is_unicast ? READ_ONCE(awdl_attempts) : 3;
	item->enqueued_ns = ktime_get_ns();
	if (fc == 0x0088 && is_unicast && len > AWDL_AGG_QOS_HDR &&
	    !(hdr[24] & 0x80) && (len - AWDL_AGG_QOS_HDR) <= AWDL_AGG_MAX_MSDU) {
		item->agg.eligible = 1;
		memcpy(item->agg.ra, hdr + 4, 6);
		memcpy(item->agg.ta, hdr + 10, 6);
		item->agg.qos[0] = hdr[24];
		item->agg.qos[1] = hdr[25];
		item->agg.msdu_len = (uint16_t)(len - AWDL_AGG_QOS_HDR);
	}

	spin_lock_irqsave(&awdl_bridge_lock, flags);
	if (!awdl_bridge_accepting || !awdl_bridge_wq || awdl_bridge_vdev != vdev) {
		spin_unlock_irqrestore(&awdl_bridge_lock, flags);
		wlan_objmgr_vdev_release_ref(vdev, WLAN_MGMT_NB_ID);
		kfree(item);
		goto drop_skb;
	}
	item->freq = awdl_bridge_freq;
	atomic64_inc(&awdl_tx_pending);
	atomic64_inc(&awdl_tx_accepted);
	list_add_tail(&item->list, &awdl_bridge_queue);
	queue_work(awdl_bridge_wq, &awdl_bridge_work);
	spin_unlock_irqrestore(&awdl_bridge_lock, flags);
	return NETDEV_TX_OK;

drop_skb:
	atomic64_inc(&awdl_tx_dropped);
	dev_kfree_skb_any(skb);
	return NETDEV_TX_OK;
}

void wma_awdl_rx_mgmt(const uint8_t *frame, uint32_t len, uint16_t freq,
		      int32_t rssi)
{
	struct net_device *dev;
	struct sk_buff *skb;
	uint8_t *p;
	uint16_t fc, flags;

	if (!frame || len < 28)
		return;
	if (!READ_ONCE(awdl_bridge_accepting))
		return;

	fc = frame[0] | ((uint16_t)frame[1] << 8);
	if (fc != 0x00d0 && fc != 0x00e0)
		return;

	atomic64_inc(&awdl_rx_mgmt_all);
	/* Apple AWDL Vendor-Specific Action: cat=127, OUI=00:17:f2 */
	if (frame[24] != 127 || frame[25] != 0x00 ||
	    frame[26] != 0x17 || frame[27] != 0xf2)
		return;

	atomic64_inc(&awdl_rx_mgmt_ok);
	pr_info_ratelimited("AWDLRX: action peer=%pM freq=%u rssi=%d len=%u (tot=%lld)\n",
			    frame + 10, freq, rssi, len,
			    (long long)atomic64_read(&awdl_rx_mgmt_ok));

	rcu_read_lock();
	dev = READ_ONCE(awdl_bridge_dev);
	if (!dev || dev->type != ARPHRD_IEEE80211_RADIOTAP ||
	    !netif_running(dev)) {
		rcu_read_unlock();
		return;
	}
	/* Build 15-byte radiotap header: Channel (10..13) + dBm AntSignal (14) */
	skb = netdev_alloc_skb_ip_align(dev, 15 + len);
	if (skb) {
		p = skb_put(skb, 15);
		memset(p, 0, 15);
		p[0] = 0; p[1] = 0;   /* version, pad */
		p[2] = 15; p[3] = 0;  /* length = 15 */
		/* present: bit 3 (Channel) | bit 5 (dBm Antenna Signal) */
		p[4] = (1 << 3) | (1 << 5);
		/* align channel to offset 10 (pad 2 bytes at 8..9) */
		p[10] = freq & 0xff;
		p[11] = (freq >> 8) & 0xff;
		flags = (freq >= 5000) ? 0x0140 : 0x00a0; /* 5G OFDM / 2G CCK */
		p[12] = flags & 0xff;
		p[13] = (flags >> 8) & 0xff;
		p[14] = (uint8_t)(int8_t)(rssi ? rssi : -65);
		memcpy(skb_put(skb, len), frame, len);
		skb->dev = dev;
		skb->protocol = htons(ETH_P_802_2);
		skb_reset_mac_header(skb);
		skb->pkt_type = PACKET_OTHERHOST;
		dev->stats.rx_packets++;
		dev->stats.rx_bytes += skb->len;
		netif_rx_ni(skb);
	}
	rcu_read_unlock();
}

int wma_awdl_set_raw_decap(uint8_t vdev_id, bool enable)
{
	tp_wma_handle wma = cds_get_context(QDF_MODULE_ID_WMA);
	QDF_STATUS status;

	if (!wma || !wma->wmi_handle || vdev_id >= wma->max_bssid)
		return -EINVAL;
	status = wma_vdev_set_param(wma->wmi_handle, vdev_id,
				    WMI_VDEV_PARAM_RX_DECAP_TYPE,
				    enable ? 0 : 2); /* 0=RAW, 2=Ethernet2 */
	pr_info("AWDL: set vdev=%u rx_decap_type=%u status=%d\n",
		vdev_id, enable ? 0 : 2, status);
	return QDF_IS_STATUS_ERROR(status) ? -EIO : 0;
}

void wma_awdl_bridge_get_stats(char *buf, size_t len)
{
	unsigned long flags;
	bool rx_active, rx_armed;
	int rx_reply;

	spin_lock_irqsave(&awdl_rx_filter_lock, flags);
	rx_active = awdl_rx_filter_active;
	rx_armed = awdl_rx_filter_armed;
	rx_reply = awdl_rx_filter_reply_status;
	spin_unlock_irqrestore(&awdl_rx_filter_lock, flags);

	scnprintf(buf, len,
		  "tx_acc=%lld tx_sub=%lld tx_cmp=%lld tx_drop=%lld tx_pend=%lld tx_amsdu=%lld tx_st=%lld rx_mgmt=%lld/%lld rx_flt=%u/%u(%d)",
		  (long long)atomic64_read(&awdl_tx_accepted),
		  (long long)atomic64_read(&awdl_tx_submitted),
		  (long long)atomic64_read(&awdl_tx_completed),
		  (long long)atomic64_read(&awdl_tx_dropped),
		  (long long)atomic64_read(&awdl_tx_pending),
		  (long long)atomic64_read(&awdl_tx_amsdu_frames),
		  (long long)atomic64_read(&awdl_tx_last_status),
		  (long long)atomic64_read(&awdl_rx_mgmt_ok),
		  (long long)atomic64_read(&awdl_rx_mgmt_all),
		  rx_armed, rx_active, rx_reply);
}

static int awdl_tx_stats_get(char *buf, const struct kernel_param *kp)
{
	char tmp[224];

	(void)kp;
	wma_awdl_bridge_get_stats(tmp, sizeof(tmp));
	return scnprintf(buf, 256, "%s\n", tmp);
}
static const struct kernel_param_ops awdl_tx_stats_ops = {
	.get = awdl_tx_stats_get,
};
module_param_cb(awdl_tx_stats, &awdl_tx_stats_ops, NULL, 0444);
MODULE_PARM_DESC(awdl_tx_stats, "AWDL TX bridge and RX MAC filter counters");

#endif /* _WMA_AWDL_BRIDGE_H_ */
