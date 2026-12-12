# Documents and text differences

Use java.nio.file directly for ordinary file work. Reading or writing text and bytes, copying/moving, walking directories, obtaining attributes, selecting paths and retaining information require no escorIA Operation or parallel filesystem contracts. Use ordinary Java filesystem semantics and the owner's OS permissions. No additional link, absolute-path, collision or integrity policy belongs to the application. Code that needs a specific filesystem behaviour chooses the relevant Java options.

Useful exposed document acquisition can extract native text from a supplied PDF or DOCX using PDFBox or POI. Return the actual text with page association where it is meaningful; a small ordinary value is sufficient. Keep page rendering as a reusable acquisition capability when needed to obtain a BufferedImage from a PDF. Do not model ordinary text files as another document subsystem. Use installed codecs and the library's real behaviour; do not introduce a separate permission policy.

Identifying changed ranges in two text versions is a useful independent computation for selective reprocessing. Use an ordinary line-diff implementation (java-diff-utils), returning actual changed line ranges. The caller chooses how to use them. Do not create a file-management API around the algorithm.

Verify useful document content, source/page association, raster output and actual differences. Ordinary acquisition and effects performed by Routines are verified through their actual Java behaviour, not extra file Operations.
