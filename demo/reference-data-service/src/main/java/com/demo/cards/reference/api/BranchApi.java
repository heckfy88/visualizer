package com.demo.cards.reference.api;

import com.demo.cards.reference.model.Branch;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/** Published API of the branch dictionary; the controller implements it. */
public interface BranchApi {

    @Operation(summary = "Read a branch")
    @GetMapping("/api/v1/branches/{branchCode}")
    Branch getBranch(@PathVariable("branchCode") String branchCode);
}
