import json, numpy as np, onnxruntime as ort
from tokenizers import Tokenizer
from pathlib import Path
tokenizer=Tokenizer.from_file("tokenizer.json")
tokenizer.no_padding()
tokenizer.no_truncation()
options=ort.SessionOptions()
options.intra_op_num_threads=2
options.inter_op_num_threads=1
expected=json.loads(Path("vectors-2.json").read_text())
for model in ("e5.onnx","e5-reference.onnx"):
    session=ort.InferenceSession(model,sess_options=options,providers=["CPUExecutionProvider"])
    deviations=[]; cosines=[]
    for text,actual in expected.items():
        enc=tokenizer.encode(text)
        assert enc.ids==actual["ids"]
        data={name:np.array([val],dtype=np.int64) for name,val in [
            ("input_ids",enc.ids),("attention_mask",enc.attention_mask),("token_type_ids",enc.type_ids)]}
        states=session.run(None,{i.name:data[i.name] for i in session.get_inputs()})[0][0]
        vector=states[np.array(enc.attention_mask,dtype=bool)].astype("float64").mean(0)
        vector/=np.linalg.norm(vector)
        deviations.append(np.max(np.abs(vector-actual["values"])))
        cosines.append(np.dot(vector,actual["values"]))
    print(model,"identical token ids for",len(expected),"max abs diff",max(deviations),"min cosine",min(cosines))
