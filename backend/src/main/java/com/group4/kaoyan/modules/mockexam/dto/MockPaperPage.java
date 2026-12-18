package com.group4.kaoyan.modules.mockexam.dto;

import java.util.List;

public record MockPaperPage(List<MockPaperSummary> items, long total) {
}
