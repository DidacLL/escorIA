# Recognition

Recognizing text from an image and transcribing a recording are independently useful capabilities. They accept ordinary Java values and return the actual recognized text and useful positions where the method supplies them. A small domain result can carry boxes or word times; do not require artificial positions or a specific model's formatting in a shared contract.

**OCR.** Initial implementation: Tesseract through Tess4J with compatible traineddata. Accept the actual image raster. ImageIO, screen capture, document rendering and preprocessing are ordinary software; no mandatory image-loading Operation. Use the chosen resource and relevant language configuration. Return actual text and positions, not invented content.

**Speech.** Initial implementation: Vosk with a compatible local language model. Read supplied recording through ordinary Java Sound conversion supported by the actual format and model. Feed samples at the configured actual rate, preserve recognizer output and supplied word timings. Do not impose proof-specific sample rate, filenames, language allowlists, file length or forced punctuation policy. Native libraries are ordinary dependencies of this implementation. Use the actual compatible installation and release resources normally.

Verify representative real recognition, actual positions/timings and compatible resource substitution where applicable. Record quality and resource observations; a model is optional and its limitations do not define the product. No common recognition service or mandatory LLM.
