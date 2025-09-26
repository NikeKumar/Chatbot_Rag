# local_rag_chatbot.py
"""
Local RAG Chatbot (single-file)
- Upload PDFs / .docx / .txt
- Builds embeddings (sentence-transformers)
- Uses FAISS if available, else numpy search
- Generates answers using Ollama (if available) or Flan-T5-small fallback
- Streamlit UI

Run:
  pip install -r requirements.txt
  streamlit run local_rag_chatbot.py
"""

import os
import tempfile
import streamlit as st
from typing import List, Tuple
import numpy as np
import math
import textwrap

# Document parsing
try:
    from PyPDF2 import PdfReader
except Exception:
    PdfReader = None

try:
    import docx
except Exception:
    docx = None

# embeddings
from sentence_transformers import SentenceTransformer

# vector store (faiss optional)
try:
    import faiss
    _HAS_FAISS = True
except Exception:
    _HAS_FAISS = False

# LLM backends
# Ollama client optional
try:
    import ollama
    _HAS_OLLAMA = True
except Exception:
    _HAS_OLLAMA = False

# HuggingFace fallback
try:
    from transformers import pipeline, AutoTokenizer, AutoModelForSeq2SeqLM
    _HAS_TRANSFORMERS = True
except Exception:
    _HAS_TRANSFORMERS = False

# ---------------------------
# Utilities: text extraction
# ---------------------------

def extract_text_from_pdf(path: str) -> str:
    if PdfReader is None:
        raise RuntimeError("PyPDF2 not installed or unavailable.")
    reader = PdfReader(path)
    out = []
    for page in reader.pages:
        text = page.extract_text()
        if text:
            out.append(text)
    return "\n".join(out)

def extract_text_from_docx(path: str) -> str:
    if docx is None:
        raise RuntimeError("python-docx not installed or unavailable.")
    doc = docx.Document(path)
    return "\n".join([p.text for p in doc.paragraphs])

def extract_text_from_txt(path: str) -> str:
    with open(path, 'r', encoding='utf-8', errors='ignore') as f:
        return f.read()

def extract_text(path: str) -> str:
    ext = path.lower().split('.')[-1]
    if ext == 'pdf':
        return extract_text_from_pdf(path)
    elif ext in ('docx', 'doc'):
        return extract_text_from_docx(path)
    else:
        return extract_text_from_txt(path)

# ---------------------------
# Chunking
# ---------------------------
def chunk_text(text: str, chunk_size: int = 500, overlap: int = 50) -> List[str]:
    """
    chunk_size in words (approx). overlap in words.
    """
    words = text.split()
    chunks = []
    i = 0
    n = len(words)
    while i < n:
        chunk = words[i:i+chunk_size]
        chunks.append(" ".join(chunk))
        i += chunk_size - overlap
    return chunks

# ---------------------------
# Embeddings and vector store
# ---------------------------

class VectorStore:
    def __init__(self, dim: int):
        self.dim = dim
        self.ids = []
        self.docs = []
        self.embs = None
        self.faiss_index = None
        if _HAS_FAISS:
            try:
                self.faiss_index = faiss.IndexFlatIP(dim)  # inner product (we'll normalize)
            except Exception:
                self.faiss_index = None

    def add(self, embeddings: List[np.ndarray], docs: List[str], ids: List[str]):
        em = np.vstack(embeddings).astype('float32')
        # normalize for cosine via inner product
        faiss.normalize_L2(em)
        if self.faiss_index is not None:
            self.faiss_index.add(em)
        else:
            if self.embs is None:
                self.embs = em
            else:
                self.embs = np.vstack([self.embs, em])
        self.docs.extend(docs)
        self.ids.extend(ids)

    def query(self, q_emb: np.ndarray, top_k: int = 3) -> List[Tuple[float,int,str]]:
        """
        returns list of tuples (score, index, doc)
        """
        q = q_emb.astype('float32').reshape(1, -1)
        faiss.normalize_L2(q)
        if self.faiss_index is not None:
            D, I = self.faiss_index.search(q, top_k)
            results = []
            for score, idx in zip(D[0], I[0]):
                if idx < 0:
                    continue
                results.append((float(score), int(idx), self.docs[idx]))
            return results
        else:
            if self.embs is None:
                return []
            sims = (self.embs @ q.T).squeeze(-1)
            # sims already cosine-ish if normalized
            top_idx = np.argsort(-sims)[:top_k]
            return [(float(sims[i]), int(i), self.docs[i]) for i in top_idx]

# ---------------------------
# LLM wrappers
# ---------------------------

def generate_with_ollama(system_prompt: str, user_prompt: str, model: str = "mistral") -> str:
    if not _HAS_OLLAMA:
        raise RuntimeError("Ollama python client not installed / unavailable.")
    try:
        # ollama.chat returns a generator like object in latest client; using basic interface
        result = ollama.chat(model=model, messages=[
            {"role":"system", "content": system_prompt},
            {"role":"user", "content": user_prompt}
        ])
        # The return structure may vary by ollama client version. Try to handle common shapes:
        if isinstance(result, dict):
            # e.g. {'message': {'content': '...'}}
            return result.get("message", {}).get("content", "") or str(result)
        else:
            # if generator-like, try to join
            return str(result)
    except Exception as e:
        raise RuntimeError(f"Ollama generation failed: {e}")

# Flan-T5 fallback (CPU friendly)
_flan_pipeline = None
def generate_with_flan(prompt: str, max_length: int = 256) -> str:
    global _flan_pipeline
    if not _HAS_TRANSFORMERS:
        raise RuntimeError("Transformers not installed or unavailable.")
    if _flan_pipeline is None:
        # load model and pipeline
        # note: flan-t5-small is small and CPU-friendly
        model_name = "google/flan-t5-small"
        try:
            _flan_pipeline = pipeline("text2text-generation", model=model_name, device=-1, max_length=max_length)
        except Exception as e:
            # more robust load fallback
            tokenizer = AutoTokenizer.from_pretrained(model_name)
            model = AutoModelForSeq2SeqLM.from_pretrained(model_name)
            _flan_pipeline = pipeline("text2text-generation", model=model, tokenizer=tokenizer, device=-1, max_length=max_length)
    out = _flan_pipeline(prompt, max_length=max_length, do_sample=False)
    if isinstance(out, list) and len(out) > 0:
        return out[0].get('generated_text') or out[0].get('text') or str(out[0])
    return str(out)

def generate_answer(context_chunks: List[str], question: str, backend_preference: str = "auto") -> str:
    """
    backend_preference: "ollama", "flan", or "auto"
    """
    system_prompt = (
        "You are a helpful assistant. Use the provided context to answer the user's question. "
        "Do NOT copy long verbatim passages; instead summarize and explain in your own words. "
        "Be concise and accurate. If the context doesn't contain the answer, say you don't know and suggest how to find it."
    )
    context = "\n\n---\n\n".join(context_chunks)
    # Keep final prompt reasonably short
    user_prompt = f"Context:\n{context}\n\nQuestion: {question}\n\nAnswer concisely in your own words."

    # Try ollama if requested and available
    if backend_preference == "ollama" or (backend_preference == "auto" and _HAS_OLLAMA):
        try:
            return generate_with_ollama(system_prompt, user_prompt, model="mistral")
        except Exception as e:
            # fallback to flan
            st.warning(f"Ollama generation failed, falling back to local Flan-T5: {e}")

    # Flan fallback
    try:
        prompt = system_prompt + "\n\n" + user_prompt
        return generate_with_flan(prompt)
    except Exception as e:
        return f"[Generation failed: {e}]"

# ---------------------------
# Main pipeline
# ---------------------------

@st.cache_resource(show_spinner=False)
def load_embedder(model_name: str = "all-MiniLM-L6-v2"):
    return SentenceTransformer(model_name)

@st.cache_resource(show_spinner=False)
def create_vector_store(dim: int):
    return VectorStore(dim)

def build_index_from_docs(paths: List[str], embedder: SentenceTransformer, vs: VectorStore, chunk_size=400, overlap=50):
    all_docs = []
    all_embs = []
    ids = []
    count = 0
    for p in paths:
        try:
            text = extract_text(p)
        except Exception as e:
            st.error(f"Failed to extract from {p}: {e}")
            continue
        chunks = chunk_text(text, chunk_size=chunk_size, overlap=overlap)
        # embed each chunk
        if len(chunks) == 0:
            continue
        embs = embedder.encode(chunks, convert_to_numpy=True, show_progress_bar=False)
        # normalize embeddings (faiss path will normalize as well)
        # add to vector store
        ids_for_chunks = [f"{os.path.basename(p)}::{i}" for i in range(len(chunks))]
        vs.add([e for e in embs], chunks, ids_for_chunks)
        count += len(chunks)
    return count

def retrieve_top_k(question: str, embedder: SentenceTransformer, vs: VectorStore, top_k=3):
    q_emb = embedder.encode([question], convert_to_numpy=True)[0]
    results = vs.query(q_emb, top_k=top_k)
    # results: list of (score, idx, doc)
    return results

# ---------------------------
# Streamlit UI
# ---------------------------

st.set_page_config(page_title="Local RAG Chatbot", layout="wide")
st.title("Local RAG Chatbot — Offline-capable")

st.markdown("""
Upload PDFs, DOCX, or TXT documents. The app will index them locally (embeddings).
Ask a question and the model will retrieve relevant chunks and *answer in its own words*.
""")

with st.sidebar:
    st.header("Settings")
    chunk_size = st.number_input("Chunk size (words)", min_value=100, max_value=1500, value=400, step=50)
    chunk_overlap = st.number_input("Chunk overlap (words)", min_value=0, max_value=500, value=50, step=10)
    top_k = st.number_input("Retrieve top-K chunks", min_value=1, max_value=10, value=3, step=1)
    backend = st.selectbox("LLM backend preference", options=["auto", "ollama (if available)", "flan-t5-small (fallback)"], index=0)
    if _HAS_FAISS:
        st.write("FAISS available: ✅")
    else:
        st.write("FAISS not available: using numpy fallback. (Works, faster installs)")

uploaded = st.file_uploader("Upload documents (PDF/DOCX/TXT). You can upload multiple.", accept_multiple_files=True, type=['pdf','docx','txt'])

# store uploaded files into temp files
uploaded_paths = []
if uploaded:
    for u in uploaded:
        # Save to temp file
        tmp = tempfile.NamedTemporaryFile(delete=False, suffix=os.path.splitext(u.name)[1])
        tmp.write(u.getvalue())
        tmp.flush()
        tmp.close()
        uploaded_paths.append(tmp.name)
    st.success(f"Saved {len(uploaded_paths)} uploaded files locally for indexing.")

# Controls for index
if 'vs' not in st.session_state:
    st.session_state['vs'] = None
if 'embedder' not in st.session_state:
    st.session_state['embedder'] = None
if 'indexed_files' not in st.session_state:
    st.session_state['indexed_files'] = []

if st.button("(Re)build index from uploaded files") and uploaded_paths:
    with st.spinner("Loading embedder..."):
        embedder = load_embedder()
        st.session_state['embedder'] = embedder
        dim = embedder.get_sentence_embedding_dimension()
        vs = create_vector_store(dim)
        st.session_state['vs'] = vs
    with st.spinner("Indexing documents (this can take a moment)..."):
        count = build_index_from_docs(uploaded_paths, embedder, vs, chunk_size=chunk_size, overlap=chunk_overlap)
        st.session_state['indexed_files'] = uploaded_paths.copy()
    st.success(f"Indexed {count} chunks from {len(uploaded_paths)} files.")

# show indexed files
if st.session_state.get('indexed_files'):
    st.write("Indexed files:")
    for p in st.session_state['indexed_files']:
        st.write(f"- {os.path.basename(p)}")

# Chat interface
st.header("Ask a question")
question = st.text_area("Type your question here", height=120)
if st.button("Get answer"):

    if not question or (not st.session_state.get('vs')) or (not st.session_state.get('embedder')):
        st.error("Please upload and index documents first (use '(Re)build index' button), then ask a question.")
    else:
        embedder = st.session_state['embedder']
        vs = st.session_state['vs']
        with st.spinner("Retrieving relevant chunks..."):
            results = retrieve_top_k(question, embedder, vs, top_k=top_k)
        if not results:
            st.warning("No indexed chunks found. Rebuild index or upload documents.")
        else:
            # display retrieved chunks (brief)
            st.subheader("Retrieved context (brief)")
            for score, idx, doc in results:
                # show snippet
                snippet = textwrap.shorten(doc, width=400, placeholder="...")
                st.markdown(f"> **score {score:.3f}** — {snippet}")

            # construct context list (use full docs from results)
            context_chunks = [r[2] for r in results]

            st.subheader("Answer")
            backend_choice = "auto"
            if backend.startswith("ollama"):
                backend_choice = "ollama"
            elif backend.startswith("flan"):
                backend_choice = "flan"
            else:
                backend_choice = "auto"

            try:
                with st.spinner("Generating answer (local model)..."):
                    answer = generate_answer(context_chunks, question, backend_preference=backend_choice)
                st.markdown(answer)
            except Exception as e:
                st.error(f"Generation failed: {e}")

st.markdown("---")
st.markdown("Notes:\n- For better answers, index all related project docs. \n- If your laptop cannot run big models, the Flan-T5-small fallback will still generate rephrased answers (CPU). \n- Ollama (if present) can provide higher-quality answers if you have a stronger local model installed there.")
