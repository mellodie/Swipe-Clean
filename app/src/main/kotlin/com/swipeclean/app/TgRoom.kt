package com.swipeclean.app

/** Ortak karar durumu. Tek kişi bile "sil" derse ve başkası "sakla" derse SPLIT (anlaşmazlık). */
enum class Verdict { NONE, WAITING, KEEP, DELETE, SPLIT }

object TgVerdict {
    /** [votes]: pid -> 1 (sakla) / 2 (sil). [online]: şu an odada çevrimiçi kişi sayısı. */
    fun of(votes: Map<Int, Int>, online: Int): Verdict {
        var keep = 0
        var del = 0
        for (v in votes.values) {
            if (v == Tm.V_KEEP) keep++ else if (v == Tm.V_DELETE) del++
        }
        if (keep == 0 && del == 0) return Verdict.NONE
        if (keep > 0 && del > 0) return Verdict.SPLIT
        val need = if (online < 1) 1 else online
        return if (keep > 0) (if (keep >= need) Verdict.KEEP else Verdict.WAITING)
        else (if (del >= need) Verdict.DELETE else Verdict.WAITING)
    }
}

/**
 * Odanın herkesçe aynı görülen durumu. Sunucu yalnızca kendi yayınladığı mesajları uygulayarak değiştirir,
 * istemciler de aynı mesajları aynı kodla uygular; böylece iki taraf aynı sonuca varır.
 */
class RoomModel {
    @Volatile var roomName: String = ""
    @Volatile var ownerPid: Int = 0
    @Volatile var state: Int = Tm.S_LOBBY
    @Volatile var nav: ItemKey? = null
    @Volatile var navSeq: Int = 0
    @Volatile var view: ViewState? = null
    @Volatile var version: Int = 0

    private val memberMap = LinkedHashMap<Int, Member>()
    private val itemMap = LinkedHashMap<ItemKey, SharedItem>()
    private val voteMap = HashMap<ItemKey, HashMap<Int, Int>>()

    @Synchronized
    fun clear() {
        roomName = ""
        ownerPid = 0
        state = Tm.S_LOBBY
        nav = null
        navSeq = 0
        view = null
        memberMap.clear()
        itemMap.clear()
        voteMap.clear()
        version++
    }

    @Synchronized
    fun apply(type: Int, payload: ByteArray) {
        val r = Rd(payload)
        when (type) {
            Tm.E_ROOM -> {
                roomName = r.str(Tm.ROOM_NAME_MAX)
                ownerPid = r.i32()
            }
            Tm.E_ROSTER -> {
                val l = TgCodec.decRoster(r)
                memberMap.clear()
                for (m in l) memberMap[m.pid] = m
            }
            Tm.E_SESSION -> {
                val s = r.u8()
                if (s < 0 || s > Tm.S_ENDED) throw TgProtocolException("state")
                state = s
            }
            Tm.E_ITEMS_ADD -> {
                for (it in TgCodec.decItems(r)) {
                    if (itemMap.size >= Tm.MAX_ITEMS_TOTAL && !itemMap.containsKey(it.key)) continue
                    itemMap[it.key] = it
                }
            }
            Tm.E_ITEMS_DEL -> {
                for (k in TgCodec.decKeys(r)) {
                    itemMap.remove(k)
                    voteMap.remove(k)
                    if (nav == k) {
                        nav = null
                        view = null
                    }
                }
            }
            Tm.E_NAV -> {
                val has = r.bool()
                val k = if (has) TgCodec.readKey(r) else null
                val seq = r.i32()
                nav = k
                navSeq = seq
                view = null
            }
            Tm.E_VIEW -> view = TgCodec.decView(r)
            Tm.E_TALLY -> {
                val k = TgCodec.readKey(r)
                val n = r.u8()
                val m = HashMap<Int, Int>()
                for (i in 0 until n) {
                    val pid = r.i32()
                    val v = r.u8()
                    if (v == Tm.V_KEEP || v == Tm.V_DELETE) m[pid] = v
                }
                if (m.isEmpty()) voteMap.remove(k) else if (itemMap.containsKey(k)) voteMap[k] = m
            }
            else -> return
        }
        version++
    }

    // ---- okuma (kopya döner; arayüz iş parçacığı güvenle kullanır) ----

    @Synchronized fun members(): List<Member> = ArrayList(memberMap.values)
    @Synchronized fun member(pid: Int): Member? = memberMap[pid]
    @Synchronized fun items(): List<SharedItem> = ArrayList(itemMap.values)
    @Synchronized fun item(key: ItemKey): SharedItem? = itemMap[key]
    @Synchronized fun itemCount(): Int = itemMap.size
    @Synchronized fun votesOf(key: ItemKey): Map<Int, Int> = HashMap(voteMap[key] ?: emptyMap())
    @Synchronized fun onlineCount(): Int = memberMap.values.count { it.online }
    @Synchronized fun verdictOf(key: ItemKey): Verdict = TgVerdict.of(voteMap[key] ?: emptyMap(), onlineCount())
    @Synchronized fun navItem(): SharedItem? = nav?.let { itemMap[it] }
    @Synchronized fun itemsOf(pid: Int): List<SharedItem> = itemMap.values.filter { it.key.owner == pid }
    @Synchronized fun keysVotedBy(pid: Int): List<ItemKey> = voteMap.filter { it.value.containsKey(pid) }.map { it.key }
}

/**
 * Sunucu telefonunun oda mantığı (saf, soket yok). Her istek burada DOĞRULANIR ve kabul edilirse
 * herkese yayınlanacak olay mesajına çevrilir. Gönderenin kimliği (pid) bağlantıdan gelir, mesajdan değil.
 */
class RoomCore(roomName: String, ownerName: String, private val sink: (Msg) -> Unit, private val maxMembers: Int = Tm.MAX_MEMBERS) {
    val model = RoomModel()
    private var nextPid = 1
    private val offlineSince = HashMap<Int, Long>()

    init {
        model.apply(Tm.E_ROOM, TgCodec.encRoom(cleanName(roomName, "Swipe Clean odası", Tm.ROOM_NAME_MAX), 0))
        model.apply(Tm.E_ROSTER, TgCodec.encRoster(listOf(Member(0, cleanName(ownerName, "Oda sahibi", Tm.NAME_MAX), true, false, false))))
    }

    companion object {
        fun cleanName(s: String, def: String, max: Int): String {
            val sb = StringBuilder()
            var lastSpace = false
            for (ch in s) {
                if (ch.isISOControl()) continue
                if (ch.isWhitespace()) {
                    if (!lastSpace && sb.isNotEmpty()) sb.append(' ')
                    lastSpace = true
                } else {
                    sb.append(ch)
                    lastSpace = false
                }
            }
            val t = sb.toString().trim()
            val cut = if (t.length > max) t.substring(0, max).trim() else t
            return if (cut.isEmpty()) def else cut
        }
    }

    private fun emit(type: Int, payload: ByteArray) {
        model.apply(type, payload)
        sink(Msg(type, payload))
    }

    private fun emitRoster(list: Collection<Member>) = emit(Tm.E_ROSTER, TgCodec.encRoster(list))

    @Synchronized
    fun addMember(name: String): Member? {
        val cur = model.members()
        if (cur.size >= maxMembers) return null
        val clean = cleanName(name, "Misafir", Tm.NAME_MAX)
        var unique = clean
        var n = 2
        while (cur.any { it.name.equals(unique, ignoreCase = true) }) {
            unique = clean.take(Tm.NAME_MAX - 3).trim() + " " + n
            n++
        }
        val m = Member(nextPid++, unique, true, false, false)
        emitRoster(cur + m)
        return m
    }

    @Synchronized
    fun setOnline(pid: Int, on: Boolean, now: Long = System.currentTimeMillis()) {
        val cur = model.members()
        val old = cur.firstOrNull { it.pid == pid } ?: return
        if (old.online == on) return
        if (on) offlineSince.remove(pid) else offlineSince[pid] = now
        emitRoster(cur.map { if (it.pid == pid) Member(pid, it.name, on, if (on) it.voiceOn else false, it.muted) else it })
    }

    @Synchronized
    fun removeMember(pid: Int) {
        if (pid == 0) return
        val cur = model.members()
        if (cur.none { it.pid == pid }) return
        val mine = model.itemsOf(pid).map { it.key }
        val voted = model.keysVotedBy(pid).filter { !mine.contains(it) }
        var i = 0
        while (i < mine.size) {
            val part = mine.subList(i, minOf(mine.size, i + 100))
            emit(Tm.E_ITEMS_DEL, TgCodec.encKeys(part))
            i += 100
        }
        for (k in voted) {
            val v = HashMap(model.votesOf(k))
            v.remove(pid)
            emit(Tm.E_TALLY, TgCodec.encTally(k, v))
        }
        offlineSince.remove(pid)
        emitRoster(cur.filter { it.pid != pid })
    }

    /** Uzun süredir çevrimdışı olanları çıkarır. Çıkarılanların pid listesini döner. */
    @Synchronized
    fun purgeOffline(now: Long, graceMs: Long): List<Int> {
        val gone = ArrayList<Int>()
        for ((pid, since) in HashMap(offlineSince)) if (now - since >= graceMs) gone.add(pid)
        for (pid in gone) removeMember(pid)
        return gone
    }

    /** @return kabul edilen öğe sayısı */
    @Synchronized
    fun addItems(pid: Int, items: List<SharedItem>): Int {
        if (model.state == Tm.S_ENDED) return 0
        val m = model.member(pid) ?: return 0
        if (!m.online) return 0
        var mine = model.itemsOf(pid).size
        var total = model.itemCount()
        val ok = ArrayList<SharedItem>()
        for (it in items) {
            val key = ItemKey(pid, it.key.id)
            val exists = model.item(key) != null
            if (!exists) {
                if (mine >= Tm.MAX_ITEMS_PER_MEMBER || total >= Tm.MAX_ITEMS_TOTAL) continue
                mine++
                total++
            }
            val thumb = if (it.thumb.size > 24 * 1024) ByteArray(0) else it.thumb
            ok.add(SharedItem(key, it.isVideo, cleanName(it.name, "Dosya", Tm.ITEM_NAME_MAX), it.w, it.h, it.size, it.durMs, thumb))
        }
        var i = 0
        while (i < ok.size) {
            emit(Tm.E_ITEMS_ADD, TgCodec.encItems(ok.subList(i, minOf(ok.size, i + 16))))
            i += 16
        }
        return ok.size
    }

    @Synchronized
    fun delItems(pid: Int, ids: List<Long>) {
        val keys = ids.map { ItemKey(pid, it) }.filter { model.item(it) != null }
        var i = 0
        while (i < keys.size) {
            emit(Tm.E_ITEMS_DEL, TgCodec.encKeys(keys.subList(i, minOf(keys.size, i + 100))))
            i += 100
        }
    }

    @Synchronized
    fun vote(pid: Int, key: ItemKey, v: Int): Boolean {
        if (model.state != Tm.S_ACTIVE) return false
        val m = model.member(pid) ?: return false
        if (!m.online) return false
        if (v < 0 || v > 2) return false
        if (model.item(key) == null) return false
        val votes = HashMap(model.votesOf(key))
        if (v == Tm.V_NONE) votes.remove(pid) else votes[pid] = v
        emit(Tm.E_TALLY, TgCodec.encTally(key, votes))
        return true
    }

    /** Sadece oda sahibi (pid 0) gezinebilir. */
    @Synchronized
    fun setNav(pid: Int, key: ItemKey?): Boolean {
        if (pid != 0 || model.state != Tm.S_ACTIVE) return false
        if (key != null && model.item(key) == null) return false
        emit(Tm.E_NAV, TgCodec.encNav(key, model.navSeq + 1))
        return true
    }

    @Synchronized
    fun setView(pid: Int, v: ViewState): Boolean {
        if (pid != 0 || model.state != Tm.S_ACTIVE) return false
        if (model.nav != v.key) return false
        emit(Tm.E_VIEW, TgCodec.encView(v))
        return true
    }

    /** Sadece oda sahibi: bekleme→aktif, aktif↔duraklat, herhangi→bitti. */
    @Synchronized
    fun setSession(pid: Int, s: Int): Boolean {
        if (pid != 0) return false
        val cur = model.state
        val ok = when (s) {
            Tm.S_ACTIVE -> cur == Tm.S_LOBBY || cur == Tm.S_PAUSED
            Tm.S_PAUSED -> cur == Tm.S_ACTIVE
            Tm.S_ENDED -> cur != Tm.S_ENDED
            else -> false
        }
        if (!ok) return false
        emit(Tm.E_SESSION, byteArrayOf(s.toByte()))
        return true
    }

    @Synchronized
    fun setMic(pid: Int, voiceOn: Boolean, muted: Boolean) {
        val cur = model.members()
        val old = cur.firstOrNull { it.pid == pid } ?: return
        if (old.voiceOn == voiceOn && old.muted == muted) return
        emitRoster(cur.map { if (it.pid == pid) Member(pid, it.name, it.online, voiceOn, muted) else it })
    }

    /** Yeni katılan / geri dönen istemciye gönderilecek tam durum (sırası önemli). */
    @Synchronized
    fun snapshot(): List<Msg> {
        val out = ArrayList<Msg>()
        out.add(Msg(Tm.E_ROOM, TgCodec.encRoom(model.roomName, 0)))
        out.add(Msg(Tm.E_SESSION, byteArrayOf(model.state.toByte())))
        out.add(Msg(Tm.E_ROSTER, TgCodec.encRoster(model.members())))
        val items = model.items()
        var i = 0
        while (i < items.size) {
            out.add(Msg(Tm.E_ITEMS_ADD, TgCodec.encItems(items.subList(i, minOf(items.size, i + 16)))))
            i += 16
        }
        val nav = model.nav
        if (nav != null) out.add(Msg(Tm.E_NAV, TgCodec.encNav(nav, model.navSeq)))
        val v = model.view
        if (v != null) out.add(Msg(Tm.E_VIEW, TgCodec.encView(v)))
        for (it in items) {
            val votes = model.votesOf(it.key)
            if (votes.isNotEmpty()) out.add(Msg(Tm.E_TALLY, TgCodec.encTally(it.key, votes)))
        }
        return out
    }
}
