import open_clip
import torch
import torch.nn.functional as F


def load(files, device):
    """files: name -> path, checksums verified. Returns batch (B,3,224,224) -> one number per image."""
    clip = open_clip.create_model("ViT-B-32-quickgelu", pretrained=str(files["clip_vit_b_32_openai.safetensors"]))
    clip = clip.eval().to(device)
    head = torch.nn.Linear(512, 1)
    head.load_state_dict(torch.load(files["sa_0_4_vit_b_32_linear.pth"], map_location="cpu", weights_only=True))
    head = head.to(device)
    return lambda x: head(F.normalize(clip.encode_image(x).float(), dim=-1))
