# Independent numerical derivations — v1

All currency EGP; posted assertions use integer minor units (100 minor = 1 EGP). Quantities are exact decimals; no float tolerance. Rates/costs/periods marked synthetic are supplied fixture configuration, not legal or merchant defaults. `numerical-oracles.json` lists each family's exact expected fields. These calculations are not product execution.

| Family | Independent derivation |
|---|---|
| Cash | 1000+5000-400-200+100-150-3000=2350; count2360 gives+10; retain500 means actual transfer1860, not1850. External4000 adds no cash. |
| Split tender | External100 + cash150-change22 =228 coverage; cash delta128. |
| Incident | Fulfilled300-actual100=200 incident; later200 is new collection, zero new sale/stock. |
| COD | Safe1000-float200=800; courier200+cash500-change200=500; remit300 ->courier200/safe1100; total1300=1000+net300. |
| Burgers | Per burger bread1*2 + meat150g*0.08=14. Initial10*2+1500*0.08=140. Send2: stock8/1200 value112, issue28. Cancel verified1:9/1350 value126, WIP14. Started waste never deducts again. |
| Mixed start | Send5 cost70; reverse3 cost42 ->remaining ingredients112, started waste28. |
| Remake | One original waste14 +replacement cost14=28 input cost for one charged100 item; stock8/1200. |
| Cafe | Beans36g*0.50=18 +oat300ml*0.10=30 ->cost48; price60+shot10=70. Dairy untouched. |
| Inclusive/exclusive | Inclusive114/1.14=net100/tax14; exclusive100*1.14=gross114. Combined net200/tax28/gross228, not242. |
| Fixed mixed-tax reduction | Gross114+114+72=300. Fixed30 proportional shares11.40/11.40/7.20. Paid102.60/102.60/64.80 ->270. Taxable net90 each/tax12.60 each; exempt64.80 ->net244.80/tax25.20. Return one taxable line102.60 leaves167.40. |
| Remainders | Discount0.01 across equal1/1/1 lines: exact share1/3 minor each, one lowest-stable-ID remainder ->paid0.99/1/1 total2.99. Sequential current-pool cost issues3 units/value1.00:0.33,0.34,0.33; zero units/value0. |
| Charges | Item100 exclusive14%=114. Dine-in service10% of net=10 plus1.40 tax ->125.40. Delivery20+2.80 tax ->136.80. Explicit packaging5 ->141.80; voluntary tip10 changes actual custody to151.80, not sale revenue. |
| Exchanges | Return100/new130: offset100+actual30. Return100/new80: offset80+actual refund20. No wallet/cash offset. |
| Original-cost return | Opening10/value200; sell2/value40 ->8/160; receive2/value60 ->10/220; return original1/value20 ->11/240, not11/242 or11/250. Original sale40 remains with separate20 reversal. |
| Weighted barcode | Prefix21 +product00123 +grams01250 ->12 digits210012301250; EAN weighted digit sum27 gives check3. 1.250kg*80=100; at cost40 issue50, remain3.750/value150 from5/value200. At new price90 expected112.50. |
| Transfer | Source10/value250 +dest4/value80 total14/330. Dispatch4/value100 ->source6/150/transit4/100. Receive3/value75 ->dest7/155, transit1/25. Final1 ->dest8/180; no value duplication. |
| Count cut | At cut book10/count9; later sale-1 +receipt4 ->book13 and adjusted physical12. Adjustment-1 ->12/value240, reservation2/available10; never overwrite9. |
| Production | Flour500g*0.02=10 +butter100g*0.10=10 =20 issue. Actual output10 costs2 each. Sell3 ->finished7/value14, COGS6; ingredients remain500g/400g/value50. |
| Supplier acceptance | Physical24=accepted22 +rejected supplier-owned2. At10 each purchased value220, claimed240, disputed20. One replacement allowance2, not two different allowances2 each. |
| Supplier due | Invoice1000-advance200-cash500=300; credit100 ->200. Today cash500 only. |
| Invoice mismatch | Invoice10*22=220; accepted8 at agreed20 ->160 uncontested. Dispute8*2+2*22=16+44=60. |
| Supplier return | Receive10*20+10*30=500/20 avg25. Sell10 cost250 ->10/value250. Return remaining10 removes250; supplier credit300 yields separate50 variance, never inventory-50. |
| Freight | Goods100+100, unrelated service100, freight30: eligible basis200 ->15 each inventory item, service0. Inventory230+service100=obligation330; not a second freight payable. |
| Late cost |10 received,4 consumed,6 held, freight30 ->18 held +12 consumed variance. Held120+18=138; original sale80 preserved; total138+80+12=230. |
| Reports | Supply700, fully-paid documents400, collections500 (cash200/external300), incident200. Cash1000+200-50+20-30-400=740. Later incident200 ->new-session500+200=700; new sales0. |
| Restaurant rehearsal | Net issued3 equivalent burgers42=remaining ingredient reduction42; final ingredients98 +sold28+waste14=140. Customer total200=cash150+external50. Final safe550+float100=opening500+cash150. |
| Clothing rehearsal | Original180 +new130-return90 =net220; cash180+40=220. Stock initial210 ->final125, net cost85; drawer1000+220=1220. |
| Supermarket rehearsal | Initial stock48 milk +200 cheese+10 snack=258; new receipt60; net customer cost80; count shortage10 ->ending228. Customer net130+20-5=145; total cash1200+145=1345. |
| Procurement rehearsal | Original claim240-credit20+freight22=242; actual cash200 ->due42; accepted22/value242; drawer800. |
| Service |0.75h*80=60; unperformed0.25h*80=20 refund; performed40; cash1000+60-20=1040. |
| 24-hour soak |1440 cycles; retail net9/cycle ->12960/value259200. Net retail cash50 +burger100 =150/cycle;1440*150+1000=217000 cash. Supplier invoice200/cycle ->288000 due. Retail netcost20/cycle=28800; burger14/cycle=20160. |

Exact return-window boundary conventions, unsupported yield-allocation policies and fiscal mappings are not silently filled in; see OPEN-QUESTIONS.md. The inside-window ordinary timestamp is 12 days23 hours =311 hours after delivery. The source order timestamp is not the entitlement clock.
