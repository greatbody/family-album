package handler

import (
	"crypto/rand"
	"database/sql"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"image"
	_ "image/gif"
	_ "image/jpeg"
	_ "image/png"
	"io"
	"mime/multipart"
	"net/http"
	"os"
	"path/filepath"
	"strconv"
	"strings"

	"github.com/greatbody/family-album/server/model"
)

type PhotoHandler struct {
	db         *sql.DB
	uploadsDir string
}

func NewPhotoHandler(db *sql.DB, uploadsDir string) *PhotoHandler {
	return &PhotoHandler{db: db, uploadsDir: uploadsDir}
}

func (h *PhotoHandler) Upload(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
		return
	}

	if err := r.ParseMultipartForm(256 << 20); err != nil {
		writeJSON(w, http.StatusBadRequest, map[string]string{"error": "invalid multipart form"})
		return
	}

	files := r.MultipartForm.File["photos"]
	if len(files) == 0 {
		writeJSON(w, http.StatusBadRequest, map[string]string{"error": "photos field is required"})
		return
	}

	created := make([]model.Photo, 0, len(files))
	for _, header := range files {
		photo, err := h.saveUploadedPhoto(header)
		if err != nil {
			writeJSON(w, http.StatusBadRequest, map[string]string{"error": err.Error()})
			return
		}
		created = append(created, photo)
	}

	writeJSON(w, http.StatusCreated, created)
}

func (h *PhotoHandler) ListEnabled(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodGet {
		http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
		return
	}
	photos, err := model.ListPhotos(h.db, true)
	if err != nil {
		writeJSON(w, http.StatusInternalServerError, map[string]string{"error": "failed to load photos"})
		return
	}
	writeJSON(w, http.StatusOK, photos)
}

func (h *PhotoHandler) ListAll(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodGet {
		http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
		return
	}
	photos, err := model.ListPhotos(h.db, false)
	if err != nil {
		writeJSON(w, http.StatusInternalServerError, map[string]string{"error": "failed to load photos"})
		return
	}
	writeJSON(w, http.StatusOK, photos)
}

func (h *PhotoHandler) Reorder(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPut {
		http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
		return
	}

	var orders []model.PhotoOrder
	if err := json.NewDecoder(r.Body).Decode(&orders); err != nil {
		writeJSON(w, http.StatusBadRequest, map[string]string{"error": "invalid request body"})
		return
	}

	if err := model.ReorderPhotos(h.db, orders); err != nil {
		writeJSON(w, http.StatusInternalServerError, map[string]string{"error": "failed to reorder photos"})
		return
	}

	writeJSON(w, http.StatusOK, map[string]bool{"ok": true})
}

func (h *PhotoHandler) Item(w http.ResponseWriter, r *http.Request) {
	id, err := parseID(strings.TrimPrefix(r.URL.Path, "/api/photos/"))
	if err != nil {
		writeJSON(w, http.StatusNotFound, map[string]string{"error": "photo not found"})
		return
	}

	switch r.Method {
	case http.MethodDelete:
		h.delete(w, id)
	case http.MethodPut:
		h.update(w, r, id)
	default:
		http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
	}
}

func (h *PhotoHandler) delete(w http.ResponseWriter, id int64) {
	photo, err := model.DeletePhoto(h.db, id)
	if err != nil {
		if model.IsNotFound(err) {
			writeJSON(w, http.StatusNotFound, map[string]string{"error": "photo not found"})
			return
		}
		writeJSON(w, http.StatusInternalServerError, map[string]string{"error": "failed to delete photo"})
		return
	}

	if err := os.Remove(filepath.Join(h.uploadsDir, photo.Filename)); err != nil && !os.IsNotExist(err) {
		writeJSON(w, http.StatusInternalServerError, map[string]string{"error": "failed to delete file"})
		return
	}

	writeJSON(w, http.StatusOK, map[string]bool{"ok": true})
}

func (h *PhotoHandler) update(w http.ResponseWriter, r *http.Request, id int64) {
	var body struct {
		Enabled   *bool `json:"enabled"`
		SortOrder *int  `json:"sort_order"`
	}
	if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
		writeJSON(w, http.StatusBadRequest, map[string]string{"error": "invalid request body"})
		return
	}

	photo, err := model.UpdatePhoto(h.db, id, model.PhotoUpdate{Enabled: body.Enabled, SortOrder: body.SortOrder})
	if err != nil {
		if model.IsNotFound(err) {
			writeJSON(w, http.StatusNotFound, map[string]string{"error": "photo not found"})
			return
		}
		writeJSON(w, http.StatusInternalServerError, map[string]string{"error": "failed to update photo"})
		return
	}

	writeJSON(w, http.StatusOK, photo)
}

func (h *PhotoHandler) saveUploadedPhoto(header *multipart.FileHeader) (model.Photo, error) {
	src, err := header.Open()
	if err != nil {
		return model.Photo{}, err
	}
	defer src.Close()

	config, _, err := image.DecodeConfig(src)
	if err != nil {
		return model.Photo{}, fmt.Errorf("%s is not a supported image", header.Filename)
	}
	if _, err := src.Seek(0, io.SeekStart); err != nil {
		return model.Photo{}, err
	}

	filename, err := newUUIDFilename(filepath.Ext(header.Filename))
	if err != nil {
		return model.Photo{}, err
	}
	targetPath := filepath.Join(h.uploadsDir, filename)

	dst, err := os.Create(targetPath)
	if err != nil {
		return model.Photo{}, err
	}

	if _, err := io.Copy(dst, src); err != nil {
		dst.Close()
		os.Remove(targetPath)
		return model.Photo{}, err
	}
	if err := dst.Close(); err != nil {
		os.Remove(targetPath)
		return model.Photo{}, err
	}

	sortOrder, err := model.NextSortOrder(h.db)
	if err != nil {
		os.Remove(targetPath)
		return model.Photo{}, err
	}

	photo, err := model.CreatePhoto(h.db, model.Photo{
		Filename:     filename,
		OriginalName: header.Filename,
		Size:         header.Size,
		Width:        config.Width,
		Height:       config.Height,
		SortOrder:    sortOrder,
		Enabled:      true,
	})
	if err != nil {
		os.Remove(targetPath)
		return model.Photo{}, err
	}

	return photo, nil
}

func newUUIDFilename(ext string) (string, error) {
	b := make([]byte, 16)
	if _, err := rand.Read(b); err != nil {
		return "", err
	}
	b[6] = (b[6] & 0x0f) | 0x40
	b[8] = (b[8] & 0x3f) | 0x80
	encoded := hex.EncodeToString(b)
	uuid := fmt.Sprintf("%s-%s-%s-%s-%s", encoded[0:8], encoded[8:12], encoded[12:16], encoded[16:20], encoded[20:32])
	return uuid + strings.ToLower(ext), nil
}

func parseID(value string) (int64, error) {
	clean := strings.Trim(value, "/")
	if clean == "" || strings.Contains(clean, "/") {
		return 0, strconv.ErrSyntax
	}
	return strconv.ParseInt(clean, 10, 64)
}

func writeJSON(w http.ResponseWriter, status int, value any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	json.NewEncoder(w).Encode(value)
}
