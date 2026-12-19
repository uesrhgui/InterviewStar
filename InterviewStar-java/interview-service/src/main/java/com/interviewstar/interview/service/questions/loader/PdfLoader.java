/**
 * @author: 公众号：IT杨秀才
 * @doc: AI模拟面试官 - Java版（Spring AI Alibaba）
 */
package com.interviewstar.interview.service.questions.loader;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;

/**
 * PDF 文件解析器（使用 Apache PDFBox），保留旧提取逻辑并增加页数配额。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Component
public class PdfLoader {

    private static final int MAX_PAGES = Integer.parseInt(System.getenv().getOrDefault("IMPORT_MAX_PDF_PAGES", "200"));

    /**
     * 使用 PDFBox 提取 PDF 文本，保留旧空页与空文本校验并限制最多 200 页。
     *
     * @param path PDF 文件路径
     * @return 提取文本
     * @throws IOException 文件损坏、无文本或超过页数限制时抛出
     */
    public String loadPDF(String path) throws IOException {
        try (PDDocument document = Loader.loadPDF(new File(path))) {
            int totalPages = document.getNumberOfPages();
            if (totalPages == 0) {
                throw new IOException("loader: PDF 页数为 0: " + path);
            }
            if (totalPages > MAX_PAGES) {
                throw new IOException("loader: PDF 页数不能超过 " + MAX_PAGES + " 页");
            }

            PDFTextStripper stripper = new PDFTextStripper();
            String content = stripper.getText(document).trim();

            if (content.isEmpty()) {
                throw new IOException("loader: PDF 未提取到文本（可能是扫描件）: " + path);
            }
            return content;
        }
    }
}
