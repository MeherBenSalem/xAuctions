# Folia and MariaDB crash test

Folia 26.3 build 31, Temurin 25.0.5.1, MariaDB 11.4.5 (InnoDB), Windows 11. The plugin was built on JDK 21 with Java 17 bytecode. Tested jar SHA-256 `f9af867a00e9b27b64883f6ccfeb7b0889af5d942dde6b9da163435ccefa29b9`.

## Method

Run only on disposable, isolated instances. A local client joined a loopback server. A separate test plugin used the connected player and called the auction service directly. The test economy recorded balance and withdrawal count together in a separate MariaDB transaction. For the two debit checkpoints it paused inside the provider just before the update or just after commit, before returning to xAuctions. The test controller terminated the Folia process without shutdown hooks, then restarted it and reconnected the player. In the joint crash case it also terminated MariaDB before restarting either process. InnoDB logged crash recovery.

For each run compare the ledger, player inventory, active listings and seller view with the stored auction ID, buyer UUID and sold/collected flags. Use a fresh one-diamond listing worth 10 each time and keep the seller offline. The ledger and inventory below are cumulative. No manual reconciliation was performed between runs.

## Results

Before the inventory fix, terminating Folia on successful purchase left a sold row and a debit, but the diamond count fell from one to zero on reconnect. After saving player data before settlement, the same test retained the diamond.

| Final run in order | Listing ID prefix | Balance | Debits | Diamonds after reconnect | Result |
| --- | --- | ---: | ---: | ---: | --- |
| Submit two sells for one saved emerald, terminate after both callbacks | f465fc5e | 100 | 0 | 0 | One success, one rejection, one listing, no emerald in hand or inventory |
| Terminate before debit | 060620d7 | 100 | 0 | 0 | Reserved, unsold, hidden from both views |
| Terminate after debit commit | 4e84afa6 | 90 | 1 | 0 | Reserved, no second charge, requires review |
| Terminate after purchase success | 87d03a52 | 80 | 2 | 1 | Sold, visible to seller, absent from market |
| Terminate both processes after debit commit | 7429841a | 70 | 3 | 1 | Reserved after InnoDB recovery, no additional delivery |
| Provider rejects payment, reconnect normally | 31dd6e40 | 70 | 3 | 1 | Buyer cleared, exactly one diamond listing available |

## Limits

These are process termination tests with a controlled economy provider. They do not establish power-loss durability, production Vault behavior, seller payout recovery or throughput. Player saves add work on the entity thread. A held listing requires [staff reconciliation](../README.md#reviewing-interrupted-purchases). If the buyer was charged before interruption, staff must verify delivery and complete it or refund the debit before resolving the hold.
