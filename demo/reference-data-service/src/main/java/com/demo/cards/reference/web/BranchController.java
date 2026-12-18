package com.demo.cards.reference.web;

import com.demo.cards.reference.api.BranchApi;
import com.demo.cards.reference.model.Branch;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
public class BranchController implements BranchApi {

    private static final Map<String, Branch> BRANCHES = Map.of(
            "0012", new Branch("0012", "Tverskaya", "Moscow", "Tverskaya st. 7", "77", "Europe/Moscow"),
            "0105", new Branch("0105", "Nevsky", "Saint Petersburg", "Nevsky pr. 28", "78", "Europe/Moscow"));

    @Override
    public Branch getBranch(String branchCode) {
        Branch branch = BRANCHES.get(branchCode);
        if (branch == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No branch " + branchCode);
        }
        return branch;
    }
}
