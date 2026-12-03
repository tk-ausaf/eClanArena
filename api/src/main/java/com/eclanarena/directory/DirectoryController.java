package com.eclanarena.directory;

import com.eclanarena.common.Dto;
import com.eclanarena.common.PageResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Signed-in search across all clans, used by invite pickers. Rate limited by the global filter. */
@RestController
@RequestMapping("/api/v1/directory")
public class DirectoryController {
    private final DirectoryService directory;

    public DirectoryController(DirectoryService directory) {
        this.directory = directory;
    }

    @GetMapping("/players")
    public PageResponse<Dto.UserLite> players(@RequestParam(required = false) String q,
                                              @RequestParam(required = false) Integer page,
                                              @RequestParam(required = false) Integer size) {
        return directory.players(q, page, size);
    }

    @GetMapping("/clans")
    public PageResponse<DirectoryService.DirectoryClan> clans(@RequestParam(required = false) String q,
                                                              @RequestParam(required = false) Integer page,
                                                              @RequestParam(required = false) Integer size) {
        return directory.clans(q, page, size);
    }

    @GetMapping("/subteams")
    public PageResponse<DirectoryService.DirectorySubteam> subteams(@RequestParam(required = false) String q,
                                                                    @RequestParam(required = false) Integer page,
                                                                    @RequestParam(required = false) Integer size) {
        return directory.subteams(q, page, size);
    }
}
