package main

import (
	"embed"
	"flag"
	"fmt"
	"io/fs"
	"log"
	"net/http"
	"os"
	"path/filepath"

	"github.com/greatbody/family-album/server/handler"
	"github.com/greatbody/family-album/server/model"
)

//go:embed web/*
var webFiles embed.FS

func main() {
	port := flag.Int("port", 8080, "server port")
	uploadsDir := flag.String("uploads", "./uploads", "uploads directory")
	dataDir := flag.String("data", "./data", "data directory")
	flag.Parse()

	if err := os.MkdirAll(*uploadsDir, 0o755); err != nil {
		log.Fatalf("create uploads dir: %v", err)
	}
	if err := os.MkdirAll(*dataDir, 0o755); err != nil {
		log.Fatalf("create data dir: %v", err)
	}

	db, err := model.Open(filepath.Join(*dataDir, "family_album.db"))
	if err != nil {
		log.Fatalf("open database: %v", err)
	}
	defer db.Close()

	webFS, err := fs.Sub(webFiles, "web")
	if err != nil {
		log.Fatalf("load embedded web files: %v", err)
	}

	photoHandler := handler.NewPhotoHandler(db, *uploadsDir)
	settingsHandler := handler.NewSettingsHandler(db)
	adminHandler := handler.NewAdminHandler(webFS)

	mux := http.NewServeMux()
	mux.Handle("/uploads/", http.StripPrefix("/uploads/", http.FileServer(http.Dir(*uploadsDir))))
	mux.Handle("/api/photos/upload", withCORS(http.HandlerFunc(photoHandler.Upload)))
	mux.Handle("/api/photos/reorder", withCORS(http.HandlerFunc(photoHandler.Reorder)))
	mux.Handle("/api/photos/all", withCORS(http.HandlerFunc(photoHandler.ListAll)))
	mux.Handle("/api/photos", withCORS(http.HandlerFunc(photoHandler.ListEnabled)))
	mux.Handle("/api/photos/", withCORS(http.HandlerFunc(photoHandler.Item)))
	mux.Handle("/api/settings", withCORS(http.HandlerFunc(settingsHandler.Handle)))
	mux.Handle("/", adminHandler)

	addr := fmt.Sprintf(":%d", *port)
	log.Printf("family album server listening on %s", addr)
	if err := http.ListenAndServe(addr, mux); err != nil {
		log.Fatal(err)
	}
}

func withCORS(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Access-Control-Allow-Origin", "*")
		w.Header().Set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS")
		w.Header().Set("Access-Control-Allow-Headers", "Content-Type")
		if r.Method == http.MethodOptions {
			w.WriteHeader(http.StatusNoContent)
			return
		}
		next.ServeHTTP(w, r)
	})
}
