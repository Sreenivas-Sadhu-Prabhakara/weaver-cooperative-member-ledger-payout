# Weaver Cooperative Member Ledger & Payout

A free, local tool for a **handloom weaver cooperative society**: an **append-only, hash-chained** member account book covering **share capital**, **yarn issued**, **cloth collected and graded**, **cash advances**, **dividend** and the **net payout** due to each weaver, with a **printable per-member passbook**.

Part of [Open MSME](https://sreenivas-sadhu-prabhakara.github.io/openmsme/) — open-source tools for micro and small businesses in India and the Philippines. Explainer: <https://sreenivas-sadhu-prabhakara.github.io/weaver-cooperative-member-ledger-payout/>

## What it does

A primary handloom cooperative runs hundreds of weaver accounts across registers that never reconcile. This tool holds them as one ledger and works out the money:

- **Member master.** Each weaver is a member with a membership number. Entries reference the number, never a typed name, so one weaver cannot split into two accounts.
- **Two derived balances per member.** *Share capital* (what the member holds in the society) and *payable* (weaving wages + dividend earned, less yarn charged, advances taken and payouts made). The payable balance is the net amount due. Both are computed by **replaying the entries** — never stored — so a late correction gives the same total as one made in order.
- **Append-only.** No edit, no delete, no back-dating. A mistake is corrected by a **reversal** that references and negates the original; both stay visible. Recording time and the user-asserted event date are separate fields.
- **Snapshotted rates.** The metres, grade, rate and share base an amount was computed from are stored *inside* the entry, so changing a default rate later never restates a past wage.
- **Tamper-evident.** Each entry holds a SHA-256 hash of `previous hash + its own contents`. On load the tool re-walks the chain and names the first entry that no longer reconciles — catching any field edited, re-ordered or dropped outside the tool.
- **Money kept exact.** Rupee amounts are whole **paise** (`long`); cloth length and yarn quantity are exact decimals (`BigDecimal`). No binary floats. Products round **half-up**, and an amount that would round to zero is refused, not recorded as a silent "nothing".
- **Passbook.** A printable per-member statement and the same data as CSV.

## Who it's for

The secretary or clerk of a **primary handloom weaver cooperative**, and apex/federation societies that keep member accounts. One person, a shared offline computer, one data file.

## The named rules it implements

Weaving rates, yarn rates and the dividend rate are the **society's own commercial figures**, entered by you. The statutory limits a cooperative is bound by are set by the Act, its rules and the bye-laws; **this tool does not check them and makes no one compliant.**

| Area | What this tool does | Source (accessed 2026-12-29) |
|------|---------------------|------------------------------|
| Annual audit of accounts | Keeps an append-only, hash-chained ledger + printable passbook to support audit; does not perform or certify it. | Multi-State Co-operative Societies Act, 2002, **s.70** (annual audit). <https://www.indiacode.nic.in/bitstream/123456789/1914/1/aA2002-39.pdf>. A state-registered society is governed by its **State** Cooperative Societies Act instead. |
| Dividend | Credits a dividend as a % of the member's current share capital, at a rate **you enter**; rate and share base are snapshotted. The permitted ceiling is **not** checked. | Dividend only out of net profits and after the required reserve transfer; rate limit prescribed by Act/rules/bye-laws. MSCS Act, 2002, **ss.62–63**. <https://www.indiacode.nic.in/bitstream/123456789/1914/1/aA2002-39.pdf> |
| Yarn supplied to weavers | Records yarn issued and the amount charged; quantity and rate entered by you. Connects to no scheme portal. | NHDC **Yarn Supply Scheme**, part of the National Handloom Development Programme. <https://nhdc.org.in/en/Yarn> |
| Reserve & education funds, dividend ceiling | **Not modelled** — society-level appropriations of net profit, set by your Act/bye-laws. | MSCS Act, 2002, **s.63** and State Acts; figures vary. <https://www.indiacode.nic.in/bitstream/123456789/1914/1/aA2002-39.pdf> |
| GST | **Not computed.** The society accounts for GST on its supplies per its registration. | No rate is asserted by this tool; consult your tax adviser. |

Section numbers above are for the Multi-State Co-operative Societies Act, 2002. If your society is registered under a **State** Act, the equivalent provisions in that Act govern — confirm the current numbers and limits before relying on them.

## Install and run

Needs **Java 21+** and Maven.

```sh
mvn -q clean package
java -jar target/weaver-cooperative-member-ledger-payout.jar
# open http://127.0.0.1:8080/
# choose where the ledger file lives:
java -jar target/weaver-cooperative-member-ledger-payout.jar -addr 127.0.0.1:8080 -data ./society-ledger.json
```

No runtime dependencies beyond the JDK (`com.sun.net.httpserver`); JUnit is test-scope only. The interface is served locally and makes **no outbound connection**. All data lives in one JSON file.

Run the tests:

```sh
mvn -q clean package   # compiles, runs the JUnit suite, builds the jar
```

## Scope and accuracy — what it does *not* do

- A bookkeeping aid, **not a compliance or audit system**; it does not make the society or any member compliant, audited or certified.
- It does **not** know the lawful dividend ceiling, reserve/education-fund percentages, or the society's audit classification — those are your judgement under your Act and bye-laws.
- It does **not** compute GST, income tax or any statutory deduction.
- The printable passbook is **this tool's own layout**, to be checked against the register your auditor requires.
- It syncs nothing between machines. The ledger lives in one file on one computer.

## Privacy

Members' names, join dates, notes and all money entries are **sensitive personal and financial data**. They stay in the local JSON file; only the people who can read that file on that machine can read the accounts. The tool makes no outbound calls and writes no identifiers into logs or export filenames beyond the membership number you choose. Keep the file where your other member records are kept, and back it up.
