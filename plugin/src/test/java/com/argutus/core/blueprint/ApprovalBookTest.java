package com.argutus.core.blueprint;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApprovalBookTest {

    private static final String FACTION = "argutus";

    private static Blueprint design() {
        return new Blueprint("keep-1", "Keep", "Tyler", "uuid-tyler", "GENERIC",
                List.of("0,0,0,STONE"), Map.of(), Sharing.FACTION, null);
    }

    private static ApprovalBook.Approval approvalFor(Blueprint blueprint, ApprovalBook.Scope scope) {
        return new ApprovalBook.Approval(FACTION, blueprint.id(), scope, "Leader",
                123456789L, blueprint.checksum());
    }

    @Test
    void unapprovedDesignIsNotEligible() {
        assertFalse(new ApprovalBook().isEligibleForNpcBuild(design(), FACTION));
    }

    @Test
    void stockDesignsNeedNoApproval() {
        assertTrue(new ApprovalBook().isEligibleForNpcBuild(StockBlueprints.cottage(), FACTION));
        assertTrue(new ApprovalBook().isEligibleForNpcBuild(StockBlueprints.schoolhouse(), "anyone"));
    }

    @Test
    void matchingApprovalMakesEligible() {
        ApprovalBook book = new ApprovalBook();
        Blueprint blueprint = design();
        book.recordApproval(approvalFor(blueprint, ApprovalBook.Scope.LIBRARY));
        assertTrue(book.isEligibleForNpcBuild(blueprint, FACTION));
        assertFalse(book.isEligibleForNpcBuild(blueprint, "other-faction"));
    }

    @Test
    void checksumChangeMakesApprovalStale() {
        ApprovalBook book = new ApprovalBook();
        Blueprint blueprint = design();
        book.recordApproval(approvalFor(blueprint, ApprovalBook.Scope.LIBRARY));
        // The design is edited after approval: same id, different blocks.
        Blueprint edited = new Blueprint("keep-1", "Keep", "Tyler", "uuid-tyler", "GENERIC",
                List.of("0,0,0,GOLD_BLOCK"), Map.of(), Sharing.FACTION, null);
        assertTrue(book.isStale(edited, FACTION));
        assertFalse(book.isEligibleForNpcBuild(edited, FACTION));
        // Re-approving the new version restores eligibility.
        book.recordApproval(approvalFor(edited, ApprovalBook.Scope.LIBRARY));
        assertTrue(book.isEligibleForNpcBuild(edited, FACTION));
    }

    @Test
    void revocationRemovesEligibilityButLedgerKeepsHistory() {
        ApprovalBook book = new ApprovalBook();
        Blueprint blueprint = design();
        book.recordApproval(approvalFor(blueprint, ApprovalBook.Scope.ONE_BUILD));
        assertTrue(book.isEligibleForNpcBuild(blueprint, FACTION));
        assertTrue(book.revoke(FACTION, blueprint.id()));
        assertFalse(book.isEligibleForNpcBuild(blueprint, FACTION));
        assertFalse(book.revoke(FACTION, blueprint.id()));
        assertEquals(1, book.ledger().size());
        assertEquals(blueprint.id(), book.ledger().get(0).blueprintId());
    }

    @Test
    void ledgerIsAppendOnlyAcrossApprovals() {
        ApprovalBook book = new ApprovalBook();
        Blueprint blueprint = design();
        book.recordApproval(approvalFor(blueprint, ApprovalBook.Scope.ONE_BUILD));
        book.recordApproval(approvalFor(blueprint, ApprovalBook.Scope.LIBRARY));
        assertEquals(List.of(ApprovalBook.Scope.ONE_BUILD, ApprovalBook.Scope.LIBRARY),
                book.ledger().stream().map(ApprovalBook.Approval::scope).toList());
    }

    @Test
    void categoryOnPreApprovesNonPrivateDesigns() {
        ApprovalBook book = new ApprovalBook();
        book.setCategoryPolicy(FACTION, "GENERIC", true);
        assertTrue(book.isEligibleForNpcBuild(design(), FACTION));
        Blueprint privateDesign = new Blueprint("keep-1", "Keep", "Tyler", "uuid-tyler",
                "GENERIC", List.of("0,0,0,STONE"), Map.of(), Sharing.PRIVATE, null);
        assertFalse(book.isEligibleForNpcBuild(privateDesign, FACTION));
    }

    @Test
    void categoryOffVetoesEvenApprovedDesigns() {
        ApprovalBook book = new ApprovalBook();
        Blueprint blueprint = design();
        book.recordApproval(approvalFor(blueprint, ApprovalBook.Scope.LIBRARY));
        book.setCategoryPolicy(FACTION, "GENERIC", false);
        assertFalse(book.isEligibleForNpcBuild(blueprint, FACTION));
        assertFalse(book.isEligibleForNpcBuild(StockBlueprints.cottage(), FACTION));
    }

    @Test
    void roleGate() {
        assertTrue(ApprovalBook.canApprove(true, false, false));
        assertTrue(ApprovalBook.canApprove(false, true, false));
        assertTrue(ApprovalBook.canApprove(false, false, true));
        assertFalse(ApprovalBook.canApprove(false, false, false));
    }
}
