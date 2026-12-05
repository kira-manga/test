# Signing mutation corrections — exact old-to-new map

All values below are literal DATA. Old bytes are the v3 frozen mutation
inputs (body-only base); new bytes are reconstructed from the declared
canonical full-framed parent by exactly one specified change. Full bytes
are in [vectors.json](vectors.json). Runtime/native/signature cases are
**NOT RUN**.

## Summary

- Corrected rows: **54** (old length always 73 bytes shorter; old input differs from the canonical parent in two fields: the declared field plus `body`).
- Retained rows: **24** (bytes unchanged; the one change is `body`; parent reference made explicit).
- Every corrected row's expected code is unchanged from v3; the correction removes the second invalid field.
- The envelope parent IDs `V2-ENV-*` are defined explicitly here; v3 only stored the envelope as a field of `V2-BODY-*`.

## Corrected rows

| Mutation ID | Artifact | Change | Old len | Old SHA-256 | New len | New SHA-256 | Expected |
| --- | --- | --- | ---: | --- | ---: | --- | --- |
| `V2-SIGN-WIN-APP-TAG` | `signed_body` | `role_tag='OTHER'` | 1146 | `c11aa37dc88d523a123000a34653ee0670046c7aacc5788e83a5c8f27e1cd129` | 1219 | `13ea466d1fa4f234501e5182918d1229a6430a75a2d1f7249ef85f0e0d76485c` | `REFUSE_ROLE` |
| `V2-SIGN-WIN-APP-TRAILING` | `signed_body` | `append 0x00` | 1182 | `9daddab0d62803630523c43f8ef30bfe24064afbbaf07dd153f0f04bca0db087` | 1255 | `2c6ca3393eda93a7cac44eb987209a05a1101993c8340efee696742d681b6a63` | `REFUSE_TRAILING` |
| `V2-ENV-WIN-APP-SIG63` | `signed_envelope` | `signature_hex='5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a'` | 1252 | `767d4a3948893fbf3d9d8f4a0deca70c39f55355ee539528cce45d9522162bf9` | 1325 | `1b54c009c801773327c09bbf4fdda8f36baa5206f245caa572ac20583cf50630` | `REFUSE_SIGNATURE_SHAPE` |
| `V2-ENV-WIN-APP-SIG65` | `signed_envelope` | `signature_hex='5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a'` | 1254 | `abf68d33d16f9b3fc0b19ae6958ba6607e8165905d6d2bb7ad300928eb80ad84` | 1327 | `b8ea5143eba639c265f45fc7543a9f1436f85f89fffb109bed45d21ce9b93b69` | `REFUSE_SIGNATURE_SHAPE` |
| `V2-ENV-WIN-APP-SIGEMPTY` | `signed_envelope` | `signature_hex=''` | 1189 | `deb94a2fd24909cdaf854ffaaea69ec5c7eb5968d3fde1392e56a7624681f70e` | 1262 | `c5fb738d63749a73ead3631d5062e14e7afbf9abb1baec57bb6ba6e0803ec2aa` | `REFUSE_SIGNATURE_SHAPE` |
| `V2-ENV-WIN-APP-TRAILING` | `signed_envelope` | `append 0x00` | 1254 | `95d12b5110107cbf847679fdd987607e34acc4aeada3f2d45393e8317fc609b6` | 1327 | `f677efe8d43537c1647417caea81ecffcc3e4e9c2979a5cdea133018720a8a81` | `REFUSE_TRAILING` |
| `V2-ENV-WIN-APP-TAG` | `signed_envelope` | `role_tag='OTHER'` | 1218 | `ad5c1fbe212da990cdb1a69fabf03d3dd40a1543a636f03172d30cddc86e5c52` | 1291 | `f9dc522dd204e384da7a5932d6b260afafe79d2107b91017fa3bcf6212c9519e` | `REFUSE_ROLE` |
| `V2-ENV-WIN-APP-PROFILE` | `signed_envelope` | `profile='ukkera.installation/self-owned-local-p256/v1'` | 1253 | `92fbf13344a7dd13cc3751e15090e100c270907f39d761ba7d137e9278e39f67` | 1326 | `d911afd7de517dcb3812b89cdfdffe3173e517332fe3a10acadcf42ffd9a1e81` | `REFUSE_PROFILE_UNSUPPORTED` |
| `V2-ENV-WIN-APP-DOMAIN` | `signed_envelope` | `domain='signed-document/v1'` | 1253 | `2a4bbd80013ec7262fc6d4c225e4c80029e72afa8545276cd5e5dd4b30a9b8f5` | 1326 | `3934546ea27693de60f8d0a9e09f621d5024ee9dc49931feca9ae1bfeb723d37` | `REFUSE_DOMAIN` |
| `V2-SIGN-WIN-SVC-TAG` | `signed_body` | `role_tag='OTHER'` | 1140 | `a82cdabec9ba5b363265b34f5f51c5b94f27a831d45e9b98ac705fb3d8271651` | 1213 | `0b67fb14a1aedcab84301e1d1abec70631457625b0f30f6d95e394c4451bc17e` | `REFUSE_ROLE` |
| `V2-SIGN-WIN-SVC-TRAILING` | `signed_body` | `append 0x00` | 1176 | `85b2eed2b7eed0b3b30f86ca2add82b6b2211479d17351e440e66a8b685ea3d2` | 1249 | `8e10761652f51f7ab3a96a7ff317e4b291b4c162aa574720c31cda138ec4326d` | `REFUSE_TRAILING` |
| `V2-ENV-WIN-SVC-SIG63` | `signed_envelope` | `signature_hex='5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a'` | 1246 | `34e43a7a09373fccd62b1c7b62af82f4411e8abe5b92f596015d11b3de156a94` | 1319 | `f1608b4b9f6f03703736894229d832ac36f078034fba1b47195c81b7ea32638a` | `REFUSE_SIGNATURE_SHAPE` |
| `V2-ENV-WIN-SVC-SIG65` | `signed_envelope` | `signature_hex='5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a'` | 1248 | `dc84f1eb330be41a3567a1ef14053a3150ff2caa7537321e637f17c813b55163` | 1321 | `d7f313b62d00a17061e09aaf859cb110bb4852abda272256ab893a798cd05ea5` | `REFUSE_SIGNATURE_SHAPE` |
| `V2-ENV-WIN-SVC-SIGEMPTY` | `signed_envelope` | `signature_hex=''` | 1183 | `07b1cf1c7b3ed1eda0d1225ae43fb32301afc4214a60111f6482919aad6861bf` | 1256 | `ff319afe94e2a52cdf2eacc9ce331f8c0c9ae460a66b6fe82a306148b445c033` | `REFUSE_SIGNATURE_SHAPE` |
| `V2-ENV-WIN-SVC-TRAILING` | `signed_envelope` | `append 0x00` | 1248 | `7da55f971e09f059dc44eaaf79777d98b7952cf77866eb5e22aa6bb7dd4aba39` | 1321 | `2ae0648dbed980847baea61f20b669e29dcf074666438949767463f6b9308918` | `REFUSE_TRAILING` |
| `V2-ENV-WIN-SVC-TAG` | `signed_envelope` | `role_tag='OTHER'` | 1212 | `29eb37019c5fe7c231fd60099b4eb61f82f25365068f18d0fb7d2b216b17ba41` | 1285 | `a454cb921379fe033c4c99ea13c3c570fb4b96db270d04e9cb42cc6eaffdf8be` | `REFUSE_ROLE` |
| `V2-ENV-WIN-SVC-PROFILE` | `signed_envelope` | `profile='ukkera.installation/self-owned-local-p256/v1'` | 1247 | `bc1a8569122ae6ea39c95b8d7d409993dd772377b071083bfbefc4644f6987c3` | 1320 | `523e797b592ba292f58ac7e170e2df302ef23291ad2aee0f2252b297d78d9fad` | `REFUSE_PROFILE_UNSUPPORTED` |
| `V2-ENV-WIN-SVC-DOMAIN` | `signed_envelope` | `domain='signed-document/v1'` | 1247 | `bcf47bac774b19e1eb756b6bdbb0dac9d3585ac1ed688be3496ba94e568c4dd0` | 1320 | `33fe9b09f874c96706b05c6c0072942d820a72392ad0a32e5abe6ffe86929bcc` | `REFUSE_DOMAIN` |
| `V2-SIGN-WIN-PKG-SVC-TAG` | `signed_body` | `role_tag='OTHER'` | 1233 | `7757876d04baaaaa2aad2ae7d61e855e7f047f8fcab76f10d01afd7803fbae44` | 1306 | `265c6b9fa10fc8ef4c4ebdcc3adaa6863af64d87779e8973105baded13a25f1c` | `REFUSE_ROLE` |
| `V2-SIGN-WIN-PKG-SVC-TRAILING` | `signed_body` | `append 0x00` | 1269 | `753e63baf7e7d61fdbf5f9d6ea1b997f6fc62ad2c9f212df11a17d250f7f9a55` | 1342 | `0764008f6d44e813b7d1ff502397c18f40f7bfd1d127e52d412254b54b0ef985` | `REFUSE_TRAILING` |
| `V2-ENV-WIN-PKG-SVC-SIG63` | `signed_envelope` | `signature_hex='5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a'` | 1339 | `0e9923476e18aeb6d00fe463dc5daa92793c4c418f8a7243259739b52e7b4b8d` | 1412 | `a5e45d3afde532bfd927ef2dc3aefdb15fc1dc895181e9bf1aecd13a802d7880` | `REFUSE_SIGNATURE_SHAPE` |
| `V2-ENV-WIN-PKG-SVC-SIG65` | `signed_envelope` | `signature_hex='5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a'` | 1341 | `b431b7eff9101ed968c301e05a13155c9cdd7e27cd7e4205ef5ce1c6121cebd9` | 1414 | `58ecbc28d74880c999f81f22cbe97867a33a22ed0fb63cbd501bce165a714643` | `REFUSE_SIGNATURE_SHAPE` |
| `V2-ENV-WIN-PKG-SVC-SIGEMPTY` | `signed_envelope` | `signature_hex=''` | 1276 | `5fa9909fcbf1f909ff3d2f1c082dc9eb20693eab1108b433ede97f555d7d808a` | 1349 | `0378db80112ea07ba68eb68a60be437768ca7d58e5c924fe7aa084c294c76919` | `REFUSE_SIGNATURE_SHAPE` |
| `V2-ENV-WIN-PKG-SVC-TRAILING` | `signed_envelope` | `append 0x00` | 1341 | `49dc566a63255ea47a58d5461ddc6be5286be31c4562fc0974f1ea2daa1ea519` | 1414 | `e5655739d206a769454b4dbe71d4957758346bb61e74bdb66d43e2b7550a46d9` | `REFUSE_TRAILING` |
| `V2-ENV-WIN-PKG-SVC-TAG` | `signed_envelope` | `role_tag='OTHER'` | 1305 | `cb4bbfd87404a0cdd59a66c8f3b4ee600418b779247fffbd70e9c22c479452e5` | 1378 | `24695136ada55fd0f69ea5e5d18664f7025be06493f776d8ff0d95ebb276b079` | `REFUSE_ROLE` |
| `V2-ENV-WIN-PKG-SVC-PROFILE` | `signed_envelope` | `profile='ukkera.installation/self-owned-local-p256/v1'` | 1340 | `3c066636ccc9f183d40df9c4927d078cdae6673fa516613fca295e8af64c5a1b` | 1413 | `30f0bff2661315cf2f8034971328c3980e31271bcaa49860decce93a0f2684b8` | `REFUSE_PROFILE_UNSUPPORTED` |
| `V2-ENV-WIN-PKG-SVC-DOMAIN` | `signed_envelope` | `domain='signed-document/v1'` | 1340 | `f4c2dc9c0d178294387ee4290a2bdcdba58662af82562a18cb641a450eeaa07a` | 1413 | `e43a471b8dfe057802581bc83f299eec2c50d6b8d250d680171711fe39e9ced5` | `REFUSE_DOMAIN` |
| `V2-SIGN-MAC-SVC-TAG` | `signed_body` | `role_tag='OTHER'` | 1177 | `04cdea3e6e2b6d65246d6ffbcb81b1bd6ccd6e04eb9678f9ab1e7720f6a436d0` | 1250 | `7c92e20eee506d229b4c8961df749ff3c1f69ee4c2e953af77ef6d1266e30a40` | `REFUSE_ROLE` |
| `V2-SIGN-MAC-SVC-TRAILING` | `signed_body` | `append 0x00` | 1213 | `6be344521c71ce25a4aa21d6f6049cfee73293e41253c6cc7cf1bee0892cc147` | 1286 | `c141933181de23e8a7f861f2d7bbcc3d6fdb1e6595d23f5092cc7bcb968a7b85` | `REFUSE_TRAILING` |
| `V2-ENV-MAC-SVC-SIG63` | `signed_envelope` | `signature_hex='5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a'` | 1283 | `4225b52f0da78109be8d74894ceb7ee963161748d3e6d5735965bd9bbaced02f` | 1356 | `3637975a74d038e8c770212a5614b25648727fb9a2a624a007d43543d083fe48` | `REFUSE_SIGNATURE_SHAPE` |
| `V2-ENV-MAC-SVC-SIG65` | `signed_envelope` | `signature_hex='5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a'` | 1285 | `2aec7fb07d332969bfb534cdc2499a68f81f38b611983abcbe69ff7ca0382162` | 1358 | `10ada03b4e2da6a4daa50b63e91f90862fff7b6cfa1b8497861fb6165d5fb546` | `REFUSE_SIGNATURE_SHAPE` |
| `V2-ENV-MAC-SVC-SIGEMPTY` | `signed_envelope` | `signature_hex=''` | 1220 | `b445d2e225a5686e05b7b131ea32a609e733d01de44cdc6231b279466e307bc5` | 1293 | `ef395d2826558cf1de8e04333bac458c4876f7135787e0a2ceca660a4d600bf6` | `REFUSE_SIGNATURE_SHAPE` |
| `V2-ENV-MAC-SVC-TRAILING` | `signed_envelope` | `append 0x00` | 1285 | `171ea72eb1c30d84ed5a0f58376cf12366b83511bbd8ddfd675cb63a44d1ba76` | 1358 | `c34e50495886a3c2dd1ab5deeb5376d121419cd1a73a525c469169f71cc3121f` | `REFUSE_TRAILING` |
| `V2-ENV-MAC-SVC-TAG` | `signed_envelope` | `role_tag='OTHER'` | 1249 | `4836a32c6207bf9966aaa286f7ea0f4eb879aa4d4739d8f23fab88bb6af9baf8` | 1322 | `635ac63e383e7e1e2577a56dcbe117fcbafc3972c232b54a0c971c975a7bcffa` | `REFUSE_ROLE` |
| `V2-ENV-MAC-SVC-PROFILE` | `signed_envelope` | `profile='ukkera.installation/self-owned-local-p256/v1'` | 1284 | `b6e5a269947e5a63f34876105410075eb60fee8a12bcc4341f0d61b9eb1788b4` | 1357 | `d940e45ac202918fbd7f7c36ff8d5816c958ac7298278cd65be0c9f96bd4ae45` | `REFUSE_PROFILE_UNSUPPORTED` |
| `V2-ENV-MAC-SVC-DOMAIN` | `signed_envelope` | `domain='signed-document/v1'` | 1284 | `5c6ef6e15384d0caf10c4f834b7e5ef3fa95471ecd6986fe6bfb7234809bd057` | 1357 | `6f94824636e8f18114a8e73d34cc9dcafb9c0e4728f68c19c998b68ba550916c` | `REFUSE_DOMAIN` |
| `V2-SIGN-MAC-UI-TAG` | `signed_body` | `role_tag='OTHER'` | 1164 | `d0ffdecec2e32d7c5bcdbdccb5a8853dc3045a9b7aabf3a5ee1900da716fe301` | 1237 | `9d0cbaa3b2571dfb75fac3dfd135cdbfd36b08321a4d9613e9322679b94e1c48` | `REFUSE_ROLE` |
| `V2-SIGN-MAC-UI-TRAILING` | `signed_body` | `append 0x00` | 1200 | `5a66387c607d11ac8c0c0f5f0c730b7228e187ddc865590e1d328281e3086b97` | 1273 | `724022736bd146fd6cfeedbec3c4857a55161e7a382ceab34c320890b2531d9a` | `REFUSE_TRAILING` |
| `V2-ENV-MAC-UI-SIG63` | `signed_envelope` | `signature_hex='5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a'` | 1270 | `47fd1e682a153a83398966d650e16289c43e75dc30a0bbfad743e55a180f6851` | 1343 | `788121f7dcf224c09486fc534c2aa73c1c8f0484354e372747b468f346c3e598` | `REFUSE_SIGNATURE_SHAPE` |
| `V2-ENV-MAC-UI-SIG65` | `signed_envelope` | `signature_hex='5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a'` | 1272 | `f9a4360e1d2554044cff82d6ea074540f8b4c6e75be4e0b45fcd23847663bddf` | 1345 | `41e171d7a63094741259bccaa4c37e8d68ccb7f5899b5fc9ecdc7fb482a176d6` | `REFUSE_SIGNATURE_SHAPE` |
| `V2-ENV-MAC-UI-SIGEMPTY` | `signed_envelope` | `signature_hex=''` | 1207 | `0e21f6aa4a1a5953f711b2aa12e0585c49bfc3758292b7e90d384e6295d5c358` | 1280 | `18e0d2d0e9ff5cf061c310896b1b0f9fe4157b2a8a3e71435e183ccf0ab458ca` | `REFUSE_SIGNATURE_SHAPE` |
| `V2-ENV-MAC-UI-TRAILING` | `signed_envelope` | `append 0x00` | 1272 | `015b49c0d6e58f47365b0b804b6c9aa1a54f564f1deff0d3a2747ced08454cbc` | 1345 | `09e1c02e767b5215d267df5d3aa84062fc34be8cab1da7f9f2432e55e8a62eed` | `REFUSE_TRAILING` |
| `V2-ENV-MAC-UI-TAG` | `signed_envelope` | `role_tag='OTHER'` | 1236 | `f2f248253cb12e3764bc6d2d1e19a7428c15d3c58af00c3d893f348afa42f1a7` | 1309 | `384551a7d07cd59a0ad08e62f98aeb9f3bc485b1177b13788322e6c4f9db7e3c` | `REFUSE_ROLE` |
| `V2-ENV-MAC-UI-PROFILE` | `signed_envelope` | `profile='ukkera.installation/self-owned-local-p256/v1'` | 1271 | `7a95b1793083ae6ae4f7c085ac0f77834c3aa5fdd3721e614406fc398fa4ba53` | 1344 | `5cd2fc000ba68575180883fdcacf5795d1dc25b751d1d7aa0973add31fb0cab4` | `REFUSE_PROFILE_UNSUPPORTED` |
| `V2-ENV-MAC-UI-DOMAIN` | `signed_envelope` | `domain='signed-document/v1'` | 1271 | `9e7fc63c4fdf13b7af4169d4c67ec7057736bc14f998dcbf2afd222a3a258b45` | 1344 | `6f2a1be0607087ac821dd84d38f40a3699168290043b08766f15639877b76b20` | `REFUSE_DOMAIN` |
| `V2-SIGN-IOS-TAG` | `signed_body` | `role_tag='OTHER'` | 1135 | `a2669ac710b33195c914fcdc4e20754353fa5210a3d6cc00f76f5779920450a4` | 1208 | `ef143bef37cb355a81832fbf93e0ea5287ff27eec0eab6c0f46921ad95477313` | `REFUSE_ROLE` |
| `V2-SIGN-IOS-TRAILING` | `signed_body` | `append 0x00` | 1171 | `de1466b08e4d4cda65daec477130b53df52b25f295c62846fc340a3e586f8758` | 1244 | `7b0c2c5cb36d323360ba3063b740f70df901bf1ec21bd2935b0959ea3ea6d883` | `REFUSE_TRAILING` |
| `V2-ENV-IOS-SIG63` | `signed_envelope` | `signature_hex='5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a'` | 1241 | `c6aa625d9b91420bf287d9f17df9fb2d45a21313cbb118c4989445b52adf881a` | 1314 | `3718526fe898864f7506bdd0914f689aee291933b9e7706a40959c6de9141be1` | `REFUSE_SIGNATURE_SHAPE` |
| `V2-ENV-IOS-SIG65` | `signed_envelope` | `signature_hex='5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a'` | 1243 | `dcc2e61a6fa5bf00001bf9362a5ccd1e7ee5d6700251077704038283370abea0` | 1316 | `32ae970025a5fa8745bd9330cfe85dddfcf02496ec765da0c56e939dae29455f` | `REFUSE_SIGNATURE_SHAPE` |
| `V2-ENV-IOS-SIGEMPTY` | `signed_envelope` | `signature_hex=''` | 1178 | `83f09ea2399dac40a65b2d564fa635fb1fcd2c05d56847e9768b1c680f59e355` | 1251 | `16c7ba5e496d3bda16b124aeca44e0a5761b6c46c30bdb25779bab51be836ba4` | `REFUSE_SIGNATURE_SHAPE` |
| `V2-ENV-IOS-TRAILING` | `signed_envelope` | `append 0x00` | 1243 | `3ff376fc6ea64516d7c4cc3bf2372b848f8f8776b20e9c968c894d5376b3efa7` | 1316 | `1302b6e4e130193c450bbf5d3ffb46caed02faba044ab2499e3e5ffde394e479` | `REFUSE_TRAILING` |
| `V2-ENV-IOS-TAG` | `signed_envelope` | `role_tag='OTHER'` | 1207 | `6dec7dc5d2ce3a20d3a0f8922edcfcbad3b1b01a65676a0d89f5dcbc425a5e8c` | 1280 | `014ad54c2d3f25232f145d81443ee6f3bc264a286b7b6325dcf7341fbc4e13a4` | `REFUSE_ROLE` |
| `V2-ENV-IOS-PROFILE` | `signed_envelope` | `profile='ukkera.installation/self-owned-local-p256/v1'` | 1242 | `fcbec3434226deddb8dd1b1d3b7ad3143d7483295d43aad1e4ff29b94eb8114e` | 1315 | `f42e80b268bca114a8985a42955b41a8d1eb78c805e27257d51dd7a5e520ffd0` | `REFUSE_PROFILE_UNSUPPORTED` |
| `V2-ENV-IOS-DOMAIN` | `signed_envelope` | `domain='signed-document/v1'` | 1242 | `fa3818577270924cb08f52928df044f7c04f27effc0f837480ee5a4e1a50e49b` | 1315 | `aeb8d3faad79569e427f7a121d2023b167a999db6ee0a9671f841d7c7d08d402` | `REFUSE_DOMAIN` |

## Retained rows

| Mutation ID | Artifact | Change | Length | SHA-256 | Expected |
| --- | --- | --- | ---: | --- | --- |
| `V2-SIGN-WIN-APP-BODYONLY` | `signed_body` | `body = post-framing body` | 1181 | `f8be862e5dba31b5670772d76f7a3b7a7381ac15d950c0b123d339cbd9ab74ca` | `REFUSE_PROFILE_UNSUPPORTED` |
| `V2-SIGN-WIN-APP-EMPTY` | `signed_body` | `body = empty` | 114 | `66d9ef00f9df74097145a7f7c0697cdd84b63d4c26900c5cf7b1816d48065749` | `REFUSE_BODY_EMPTY` |
| `V2-ENV-WIN-APP-BODYONLY` | `signed_envelope` | `body = post-framing body` | 1253 | `bf45794f7007a9018cc9f2ba9174d633014af00d2407a7626ff7a69bd9babc61` | `REFUSE_PROFILE_UNSUPPORTED` |
| `V2-ENV-WIN-APP-EMPTY` | `signed_envelope` | `body = empty` | 186 | `df9d2229bbaa126e3108b90ba10126e7dac59eb9673849edd2994641f2dba0a4` | `REFUSE_BODY_EMPTY` |
| `V2-SIGN-WIN-SVC-BODYONLY` | `signed_body` | `body = post-framing body` | 1175 | `98b0828275364e2d35f9ba75abf8dce4c8c523d6ff69fe2e2bac72f6e0dab402` | `REFUSE_PROFILE_UNSUPPORTED` |
| `V2-SIGN-WIN-SVC-EMPTY` | `signed_body` | `body = empty` | 114 | `66d9ef00f9df74097145a7f7c0697cdd84b63d4c26900c5cf7b1816d48065749` | `REFUSE_BODY_EMPTY` |
| `V2-ENV-WIN-SVC-BODYONLY` | `signed_envelope` | `body = post-framing body` | 1247 | `cba332fe3fe57ad92b878661f4128cb2f3d945a4b884ae160cb4cc1041056055` | `REFUSE_PROFILE_UNSUPPORTED` |
| `V2-ENV-WIN-SVC-EMPTY` | `signed_envelope` | `body = empty` | 186 | `df9d2229bbaa126e3108b90ba10126e7dac59eb9673849edd2994641f2dba0a4` | `REFUSE_BODY_EMPTY` |
| `V2-SIGN-WIN-PKG-SVC-BODYONLY` | `signed_body` | `body = post-framing body` | 1268 | `7759777f6da80570c9b89ec41d0f5b2ba6d4413a837ea643527372e4e3495f92` | `REFUSE_PROFILE_UNSUPPORTED` |
| `V2-SIGN-WIN-PKG-SVC-EMPTY` | `signed_body` | `body = empty` | 114 | `66d9ef00f9df74097145a7f7c0697cdd84b63d4c26900c5cf7b1816d48065749` | `REFUSE_BODY_EMPTY` |
| `V2-ENV-WIN-PKG-SVC-BODYONLY` | `signed_envelope` | `body = post-framing body` | 1340 | `7cc5e5943608cc05890e498f07d9068ab820be3e472b983e4239993515338ec4` | `REFUSE_PROFILE_UNSUPPORTED` |
| `V2-ENV-WIN-PKG-SVC-EMPTY` | `signed_envelope` | `body = empty` | 186 | `df9d2229bbaa126e3108b90ba10126e7dac59eb9673849edd2994641f2dba0a4` | `REFUSE_BODY_EMPTY` |
| `V2-SIGN-MAC-SVC-BODYONLY` | `signed_body` | `body = post-framing body` | 1212 | `2380d44e36f1260d74047cabf470e09f64ff757455d90983d0a7cafa69317a29` | `REFUSE_PROFILE_UNSUPPORTED` |
| `V2-SIGN-MAC-SVC-EMPTY` | `signed_body` | `body = empty` | 114 | `66d9ef00f9df74097145a7f7c0697cdd84b63d4c26900c5cf7b1816d48065749` | `REFUSE_BODY_EMPTY` |
| `V2-ENV-MAC-SVC-BODYONLY` | `signed_envelope` | `body = post-framing body` | 1284 | `117c01f1febd47a8642f6ac4a8cf80252427d58deaa9d7373276b1e648f140c9` | `REFUSE_PROFILE_UNSUPPORTED` |
| `V2-ENV-MAC-SVC-EMPTY` | `signed_envelope` | `body = empty` | 186 | `df9d2229bbaa126e3108b90ba10126e7dac59eb9673849edd2994641f2dba0a4` | `REFUSE_BODY_EMPTY` |
| `V2-SIGN-MAC-UI-BODYONLY` | `signed_body` | `body = post-framing body` | 1199 | `e22c92f09d69974470fe9fa8a0b641f538401d30b0848e65e0a876e167afd0bd` | `REFUSE_PROFILE_UNSUPPORTED` |
| `V2-SIGN-MAC-UI-EMPTY` | `signed_body` | `body = empty` | 114 | `66d9ef00f9df74097145a7f7c0697cdd84b63d4c26900c5cf7b1816d48065749` | `REFUSE_BODY_EMPTY` |
| `V2-ENV-MAC-UI-BODYONLY` | `signed_envelope` | `body = post-framing body` | 1271 | `14668cd449dd4754292d701c55c0894406ce66d981962cf66f5db68a9beed8ba` | `REFUSE_PROFILE_UNSUPPORTED` |
| `V2-ENV-MAC-UI-EMPTY` | `signed_envelope` | `body = empty` | 186 | `df9d2229bbaa126e3108b90ba10126e7dac59eb9673849edd2994641f2dba0a4` | `REFUSE_BODY_EMPTY` |
| `V2-SIGN-IOS-BODYONLY` | `signed_body` | `body = post-framing body` | 1170 | `d7fc3af24b52504097e7031fb54ef55699d9b40cf2f77a173958370fbfbaf284` | `REFUSE_PROFILE_UNSUPPORTED` |
| `V2-SIGN-IOS-EMPTY` | `signed_body` | `body = empty` | 114 | `66d9ef00f9df74097145a7f7c0697cdd84b63d4c26900c5cf7b1816d48065749` | `REFUSE_BODY_EMPTY` |
| `V2-ENV-IOS-BODYONLY` | `signed_envelope` | `body = post-framing body` | 1242 | `1bbf9c572c3be46b4c9868100202182045b4d8e8017ef35dafcb8e22b0fdf7ad` | `REFUSE_PROFILE_UNSUPPORTED` |
| `V2-ENV-IOS-EMPTY` | `signed_envelope` | `body = empty` | 186 | `df9d2229bbaa126e3108b90ba10126e7dac59eb9673849edd2994641f2dba0a4` | `REFUSE_BODY_EMPTY` |

## Per-kind correction pattern

For every kind, each non-body-only corrected row has `old_len = new_len - 73`. The 73 bytes are the two removed framing strings: `string(profileId)` (48 bytes for v2) plus `string(native-preparation/v2)` (25 bytes). The old artifact's `field(Q)` was the 1,056–1,154-byte post-framing body, not the 1,129–1,227-byte framed record.

