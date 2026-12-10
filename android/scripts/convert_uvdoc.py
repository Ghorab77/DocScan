"""Rebuilds app/src/main/assets/uvdoc/uvdoc_fp16w.onnx from UVDoc's pretrained weights.

UVDoc (github.com/tanguymagne/UVDoc, MIT). Not run by the build: the converted model is in the
repository, because the export needs PyTorch. To check or redo it:

    git clone https://github.com/tanguymagne/UVDoc uvdoc   (commit 4c9b82b5...)
    pip install torch onnx
    python android/scripts/convert_uvdoc.py uvdoc

Only the 2-D grid output is kept. Weights are stored as float16 with a Cast to float32 in front,
so the file is half the size and ONNX Runtime folds them back to float32 when it loads the model
(results differ from float32 by at most 0.0004 on the -1..1 grid).
"""
import pathlib
import sys

import numpy as np
import onnx
import torch
from onnx import TensorProto, helper, numpy_helper

OUT = pathlib.Path(__file__).resolve().parents[1] / "app" / "src" / "main" / "assets" / "uvdoc" / "uvdoc_fp16w.onnx"


def main(repo: str) -> None:
    sys.path.insert(0, repo)
    from model import UVDocnet  # UVDoc's model.py (only torch imports)

    ckpt = torch.load(pathlib.Path(repo) / "model" / "best_model.pkl", map_location="cpu", weights_only=True)
    net = UVDocnet(num_filter=32, kernel_size=5)
    net.load_state_dict(ckpt["model_state"])
    net.eval()

    class GridOnly(torch.nn.Module):
        def __init__(self, m):
            super().__init__()
            self.m = m

        def forward(self, x):
            return self.m(x)[0]

    tmp = OUT.with_suffix(".fp32.onnx")
    torch.onnx.export(GridOnly(net), torch.rand(1, 3, 712, 488), tmp, input_names=["image"],
                      output_names=["grid"], opset_version=17, dynamo=False)

    m = onnx.load(tmp)
    g = m.graph
    inits, casts = [], []
    for init in g.initializer:
        a = numpy_helper.to_array(init)
        if a.dtype == np.float32 and a.size > 16:
            half = numpy_helper.from_array(a.astype(np.float16), init.name + "_fp16")
            inits.append(half)
            casts.append(helper.make_node("Cast", [half.name], [init.name], to=TensorProto.FLOAT, name="cast_" + init.name))
        else:
            inits.append(init)
    del g.initializer[:]
    g.initializer.extend(inits)
    nodes = list(g.node)
    del g.node[:]
    g.node.extend(casts + nodes)
    m.ir_version = 8  # ONNX Runtime 1.20 (the app's) reads IR up to 10
    onnx.checker.check_model(m)
    onnx.save(m, OUT)
    tmp.unlink()
    print(OUT, OUT.stat().st_size)


if __name__ == "__main__":
    main(sys.argv[1])
