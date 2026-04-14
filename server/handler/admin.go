package handler

import (
	"io/fs"
	"mime"
	"net/http"
	"path"
	"strings"
)

type AdminHandler struct {
	files fs.FS
}

func NewAdminHandler(files fs.FS) *AdminHandler {
	return &AdminHandler{files: files}
}

func (h *AdminHandler) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodGet && r.Method != http.MethodHead {
		http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
		return
	}

	name := strings.TrimPrefix(path.Clean(r.URL.Path), "/")
	if name == "." || name == "" {
		name = "index.html"
	}
	if name != "index.html" && name != "app.js" && name != "style.css" {
		name = "index.html"
	}

	data, err := fs.ReadFile(h.files, name)
	if err != nil {
		http.NotFound(w, r)
		return
	}

	if contentType := mime.TypeByExtension(path.Ext(name)); contentType != "" {
		w.Header().Set("Content-Type", contentType)
	}
	w.Write(data)
}
