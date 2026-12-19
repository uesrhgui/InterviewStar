/**
 * @author: 公众号：IT杨秀才
 * @doc: AI模拟面试官 - Java版（Spring AI Alibaba）
 */
package com.interviewstar.interview.service.questions.loader;

import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.springframework.stereotype.Component;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.stream.Collectors;

/**
 * DOCX 文件解析器（使用 Apache POI），保留旧段落文本提取逻辑。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Component
public class DocxLoader {

    /**
     * 使用 POI 提取 DOCX 段落文本，保留旧空内容校验。
     *
     * @param path DOCX 文件路径
     * @return 段落文本
     * @throws IOException 文件损坏或无文本时抛出
     */
    public String loadDOCX(String path) throws IOException {
        try (FileInputStream fis = new FileInputStream(path);
             XWPFDocument document = new XWPFDocument(fis)) {

            String content = document.getParagraphs().stream()
                    .map(XWPFParagraph::getText)
                    .collect(Collectors.joining("\n"))
                    .trim();

            if (content.isEmpty()) {
                throw new IOException("loader: DOCX 内容为空: " + path);
            }
            return content;
        }
    }
}
