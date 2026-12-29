/* Weaver Cooperative Member Ledger — the local interface.
 *
 * Every rule and every sum lives in the Java domain behind /api; this file only
 * draws the answers and collects input. All user text goes in with textContent,
 * never as markup. Money is only ever displayed (the server formats it) or sent
 * as the raw string the person typed (the server parses it) — no arithmetic here. */
(function () {
  "use strict";

  var meta = null;       // /api/state
  var member = null;     // the open member view
  var editing = false;   // member form is editing an existing member

  var KIND_GRP = {
    SHARE_IN: "amount", SHARE_OUT: "amount", ADVANCE: "amount", PAYOUT: "amount",
    CLOTH_RECEIPT: "cloth", YARN_ISSUE: "yarn", DIVIDEND: "dividend"
  };
  var AMOUNT_LABEL = {
    SHARE_IN: "Share capital paid in (\u20b9)", SHARE_OUT: "Refund amount (\u20b9)",
    ADVANCE: "Advance amount (\u20b9)", PAYOUT: "Payout amount (\u20b9)"
  };
  var KIND_HELP = {
    SHARE_IN: "Shares the member bought in the society. Increases their share capital.",
    SHARE_OUT: "Share capital refunded to the member. Cannot exceed what they hold.",
    ADVANCE: "Cash paid to the member against future weaving. Reduces what the society owes them.",
    PAYOUT: "A settlement paid to the member. Cannot exceed the amount now due.",
    CLOTH_RECEIPT: "Woven cloth collected. Weaving wage = length \u00d7 rate, snapshotted into the entry.",
    YARN_ISSUE: "Yarn issued to the member and charged. Recovered from what the society owes them.",
    DIVIDEND: "Dividend credited on the member's current share capital at the rate you enter."
  };

  function el(tag, cls, text) {
    var n = document.createElement(tag);
    if (cls) n.className = cls;
    if (text !== undefined && text !== null) n.textContent = String(text);
    return n;
  }
  function byId(id) { return document.getElementById(id); }
  function clear(n) { while (n.firstChild) n.removeChild(n.firstChild); }
  function chip(text, colour) { return el("span", "chip " + colour, text); }
  function button(text, onClick) { var b = el("button", "", text); b.type = "button"; b.addEventListener("click", onClick); return b; }

  /* A table with a <thead> and labelled body cells, so it can stack on a phone. */
  function board(target, headers, rows) {
    clear(target);
    var thead = el("thead"), htr = el("tr");
    headers.forEach(function (h) { htr.appendChild(el("th", "", h)); });
    thead.appendChild(htr);
    target.appendChild(thead);
    var tbody = el("tbody");
    rows.forEach(function (cells) {
      var tr = el("tr");
      if (cells._cls) tr.className = cells._cls;
      cells.forEach(function (c, i) {
        var td = el("td");
        td.setAttribute("data-label", headers[i] || "");
        if (c instanceof Node) td.appendChild(c); else td.textContent = c == null ? "" : String(c);
        tr.appendChild(td);
      });
      tbody.appendChild(tr);
    });
    target.appendChild(tbody);
  }

  function flash(msg, level) {
    var box = byId("flash");
    box.textContent = msg || "";
    if (level) box.setAttribute("data-level", level); else box.removeAttribute("data-level");
    box.hidden = !msg;
  }
  function fail(e) { flash(e.message, "bad"); }

  function api(method, path, body) {
    var opts = { method: method, headers: {} };
    if (body !== undefined) { opts.headers["Content-Type"] = "application/json"; opts.body = JSON.stringify(body); }
    return fetch(path, opts).then(function (r) {
      return r.json().then(function (j) {
        if (!r.ok) throw new Error(j && j.error ? j.error : "the tool returned " + r.status);
        return j;
      });
    });
  }
  function q(params) {
    return "?" + Object.keys(params).map(function (k) { return encodeURIComponent(k) + "=" + encodeURIComponent(params[k]); }).join("&");
  }

  /* ---------- state ---------- */

  function loadState() {
    return api("GET", "/api/state").then(function (s) {
      meta = s;
      byId("data-file").textContent = s.dataFile;
      byId("member-count").textContent = s.members.length ? s.members.length + " member(s)." : "";
      fillKinds();
      drawChain(s.chainOk, s.chainBreakAt);
      drawMembers();
    });
  }

  function drawChain(ok, at) {
    var n = byId("chain-note");
    if (ok) { n.hidden = true; return; }
    n.hidden = false;
    n.classList.add("bad");
    n.textContent = "The ledger's hash chain is broken at entry #" + at +
      ". The data file has been changed outside this tool \u2014 investigate before trusting any balance.";
  }

  function fillKinds() {
    var sel = byId("t-kind");
    if (sel.options.length) return;
    meta.kinds.forEach(function (k) { var o = el("option", "", k.label); o.value = k.code; sel.appendChild(o); });
    sel.addEventListener("change", onKind);
    byId("f-grade").addEventListener("change", prefillClothRate);
    onKind();
  }

  function drawMembers() {
    var t = byId("members");
    if (!meta.members.length) {
      board(t, ["Members"], [["No members yet. Add the society's weavers to begin."]]);
      return;
    }
    var rows = meta.members.map(function (m) {
      var due = m.payablePaise >= 0 ? "\u20b9 " + m.payable + " due" : "\u20b9 " + m.payable.replace("-", "") + " owed";
      return [m.id, m.name + (m.active ? "" : " (exited)"), "\u20b9 " + m.share, due, m.entries,
        button("Open", function () { openMember(m.id); })];
    });
    board(t, ["No.", "Name", "Share capital", "Net payable", "Entries", ""], rows);
  }

  /* ---------- member form ---------- */

  function showMemberForm(m) {
    editing = !!m;
    byId("member-form-panel").hidden = false;
    byId("member-form-title").textContent = m ? "Edit member " + m.id : "Add member";
    byId("m-id").value = m ? m.id : "";
    byId("m-id").disabled = !!m;
    byId("m-name").value = m ? m.name : "";
    byId("m-join").value = m && m.joinDate ? m.joinDate : "";
    byId("m-note").value = m ? m.note : "";
    byId("m-active-field").hidden = !m;
    byId("m-active").checked = m ? m.active : true;
    byId("m-name").focus();
  }

  byId("new-member").addEventListener("click", function () {
    member = null;
    byId("member-panel").hidden = true;
    showMemberForm(null);
    drawMembers();
  });

  byId("member-form").addEventListener("submit", function (ev) {
    ev.preventDefault();
    var body = { name: byId("m-name").value, joinDate: byId("m-join").value, note: byId("m-note").value };
    var req;
    if (editing) {
      body.active = byId("m-active").checked;
      req = api("PUT", "/api/member" + q({ id: byId("m-id").value }), body);
    } else {
      body.id = byId("m-id").value;
      req = api("POST", "/api/member", body);
    }
    req.then(function (v) { flash("Member saved.", "ok"); showMember(v); return loadState(); }).catch(fail);
  });

  byId("edit-member").addEventListener("click", function () { if (member) showMemberForm(member); });

  /* ---------- one member ---------- */

  function openMember(id) {
    api("GET", "/api/member" + q({ id: id })).then(function (v) { flash(""); showMember(v); drawMembers(); }).catch(fail);
  }

  function showMember(v) {
    member = v;
    byId("member-form-panel").hidden = true;
    byId("member-panel").hidden = false;
    drawVerdict();
    drawTotals();
    drawPassbook();
    if (!byId("t-date").value) byId("t-date").value = meta.today;
    byId("open-passbook").href = "/api/passbook.html" + q({ id: v.id });
    byId("csv-passbook").href = "/api/passbook.csv" + q({ id: v.id });
  }

  function update(promise, message) {
    return promise.then(function (v) { flash(message, "ok"); showMember(v); return loadState(); }).catch(fail);
  }

  function drawVerdict() {
    var box = byId("verdict");
    clear(box);
    var owed = member.payablePaise >= 0;
    box.className = "result-primary " + (owed ? "verdict-ok" : "verdict-bad");
    box.appendChild(el("div", "k", "Member " + member.id + " \u00b7 " + member.name + (member.active ? "" : " \u00b7 exited")));
    box.appendChild(el("div", "v", owed
      ? "\u20b9 " + member.payable + " due to the member"
      : "\u20b9 " + member.payable.replace("-", "") + " owed by the member"));
    box.appendChild(el("div", "sub", "Share capital \u20b9 " + member.share + " \u00b7 " + member.lines.length + " entries"));
  }

  function drawTotals() {
    var g = byId("totals");
    clear(g);
    function line(label, value, neg, net) {
      var d = el("div", net ? "net" : "");
      d.appendChild(el("span", "", label));
      d.appendChild(el("span", "amt" + (neg ? " neg" : ""), (neg ? "\u2212 \u20b9 " : "\u20b9 ") + value.replace("-", "")));
      g.appendChild(d);
    }
    line("Cloth weaving wages", member.totals.CLOTH_RECEIPT, false);
    line("Dividend credited", member.totals.DIVIDEND, false);
    line("Yarn charged", member.totals.YARN_ISSUE, true);
    line("Advances taken", member.totals.ADVANCE, true);
    line("Payouts made", member.totals.PAYOUT, true);
    line(member.payablePaise >= 0 ? "Net payable now" : "Net owed by member", member.payable, member.payablePaise < 0, true);
  }

  function effect(ln) {
    var d = ln.shareDelta !== "0.00" ? ln.shareDelta : ln.payableDelta;
    var neg = d.indexOf("-") === 0;
    return (neg ? "\u2212 \u20b9 " : "+ \u20b9 ") + d.replace("-", "");
  }

  function drawPassbook() {
    var t = byId("passbook");
    if (!member.lines.length) {
      board(t, ["Passbook"], [["No entries yet. An empty passbook is not a settled account."]]);
      return;
    }
    var rows = member.lines.slice().reverse().map(function (ln) {
      var particulars = ln.particulars + (ln.note ? (ln.particulars ? " \u00b7 " : "") + ln.note : "");
      var act = "";
      if (ln.kind !== "REVERSAL" && !ln.reversed) {
        act = button("Reverse", function () {
          if (!window.confirm("Reverse entry #" + ln.seq + "? This adds a correcting entry; nothing is deleted.")) return;
          update(api("POST", "/api/reverse" + q({ seq: ln.seq }), { eventDate: meta.today, note: "correction" }),
            "Entry #" + ln.seq + " reversed.");
        });
      }
      var r = ["#" + ln.seq, ln.eventDate, ln.kindLabel, particulars, effect(ln),
        "\u20b9 " + ln.runningPayable, "\u20b9 " + ln.runningShare, act];
      r._cls = ln.kind === "REVERSAL" ? "reversal" : ln.reversed ? "reversed" : "";
      return r;
    });
    board(t, ["#", "Event date", "Entry", "Particulars", "Amount", "Payable after", "Share after", ""], rows);
  }

  /* ---------- transaction form ---------- */

  function onKind() {
    var kind = byId("t-kind").value;
    var grp = KIND_GRP[kind];
    document.querySelectorAll(".txn-grp").forEach(function (n) {
      var show = n.getAttribute("data-grp") === grp;
      n.hidden = !show;
      if (!show) n.querySelectorAll("input").forEach(function (i) { i.value = ""; }); // clear fields that no longer apply
    });
    if (AMOUNT_LABEL[kind]) byId("f-amount-label").textContent = AMOUNT_LABEL[kind];
    byId("kind-help").textContent = KIND_HELP[kind] || "";
  }

  function prefillClothRate() {
    var g = byId("f-grade").value.trim();
    var rate = meta.gradeRates[g];
    byId("f-rate-cloth").value = rate || ""; // clears when the grade is new or changed
  }

  byId("txn-form").addEventListener("submit", function (ev) {
    ev.preventDefault();
    if (!member) return;
    var kind = byId("t-kind").value;
    var body = { eventDate: byId("t-date").value, note: byId("t-note").value };
    if (KIND_GRP[kind] === "amount") body.amount = byId("f-amount").value;
    else if (kind === "CLOTH_RECEIPT") { body.metres = byId("f-metres").value; body.grade = byId("f-grade").value; body.rate = byId("f-rate-cloth").value; }
    else if (kind === "YARN_ISSUE") { body.quantity = byId("f-qty").value; body.unit = byId("f-unit").value; body.rate = byId("f-rate-yarn").value; }
    else if (kind === "DIVIDEND") body.ratePercent = byId("f-pct").value;
    update(api("POST", "/api/entry" + q({ id: member.id, kind: kind }), body), "Entry recorded.")
      .then(function () {
        byId("f-amount").value = ""; byId("f-metres").value = ""; byId("f-grade").value = "";
        byId("f-rate-cloth").value = ""; byId("f-qty").value = ""; byId("f-rate-yarn").value = ""; byId("f-pct").value = "";
        byId("t-note").value = "";
      });
  });

  loadState().catch(fail);
})();
