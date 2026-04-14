package model

import (
	"database/sql"
	"errors"
	"time"
)

type Photo struct {
	ID           int64     `json:"id"`
	Filename     string    `json:"filename"`
	OriginalName string    `json:"original_name"`
	Size         int64     `json:"size"`
	Width        int       `json:"width"`
	Height       int       `json:"height"`
	SortOrder    int       `json:"sort_order"`
	Enabled      bool      `json:"enabled"`
	CreatedAt    time.Time `json:"created_at"`
	URL          string    `json:"url"`
}

type PhotoUpdate struct {
	Enabled   *bool
	SortOrder *int
}

type PhotoOrder struct {
	ID        int64 `json:"id"`
	SortOrder int   `json:"sort_order"`
}

func CreatePhoto(db *sql.DB, photo Photo) (Photo, error) {
	result, err := db.Exec(
		`INSERT INTO photos(filename, original_name, size, width, height, sort_order, enabled) VALUES(?, ?, ?, ?, ?, ?, ?)`,
		photo.Filename,
		photo.OriginalName,
		photo.Size,
		photo.Width,
		photo.Height,
		photo.SortOrder,
		boolToInt(photo.Enabled),
	)
	if err != nil {
		return Photo{}, err
	}

	id, err := result.LastInsertId()
	if err != nil {
		return Photo{}, err
	}

	return GetPhotoByID(db, id)
}

func GetPhotoByID(db *sql.DB, id int64) (Photo, error) {
	row := db.QueryRow(`SELECT id, filename, original_name, size, width, height, sort_order, enabled, created_at FROM photos WHERE id = ?`, id)
	return scanPhoto(row)
}

func ListPhotos(db *sql.DB, onlyEnabled bool) ([]Photo, error) {
	query := `SELECT id, filename, original_name, size, width, height, sort_order, enabled, created_at FROM photos`
	args := []any{}
	if onlyEnabled {
		query += ` WHERE enabled = 1`
	}
	query += ` ORDER BY sort_order ASC, id ASC`

	rows, err := db.Query(query, args...)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	photos := []Photo{}
	for rows.Next() {
		photo, err := scanPhoto(rows)
		if err != nil {
			return nil, err
		}
		photos = append(photos, photo)
	}

	return photos, rows.Err()
}

func DeletePhoto(db *sql.DB, id int64) (Photo, error) {
	photo, err := GetPhotoByID(db, id)
	if err != nil {
		return Photo{}, err
	}

	result, err := db.Exec(`DELETE FROM photos WHERE id = ?`, id)
	if err != nil {
		return Photo{}, err
	}

	affected, err := result.RowsAffected()
	if err != nil {
		return Photo{}, err
	}
	if affected == 0 {
		return Photo{}, sql.ErrNoRows
	}

	return photo, nil
}

func UpdatePhoto(db *sql.DB, id int64, update PhotoUpdate) (Photo, error) {
	if update.Enabled == nil && update.SortOrder == nil {
		return GetPhotoByID(db, id)
	}

	current, err := GetPhotoByID(db, id)
	if err != nil {
		return Photo{}, err
	}

	enabled := current.Enabled
	if update.Enabled != nil {
		enabled = *update.Enabled
	}
	sortOrder := current.SortOrder
	if update.SortOrder != nil {
		sortOrder = *update.SortOrder
	}

	if _, err := db.Exec(`UPDATE photos SET enabled = ?, sort_order = ? WHERE id = ?`, boolToInt(enabled), sortOrder, id); err != nil {
		return Photo{}, err
	}

	return GetPhotoByID(db, id)
}

func ReorderPhotos(db *sql.DB, orders []PhotoOrder) error {
	if len(orders) == 0 {
		return nil
	}

	tx, err := db.Begin()
	if err != nil {
		return err
	}
	defer tx.Rollback()

	stmt, err := tx.Prepare(`UPDATE photos SET sort_order = ? WHERE id = ?`)
	if err != nil {
		return err
	}
	defer stmt.Close()

	for _, order := range orders {
		if _, err := stmt.Exec(order.SortOrder, order.ID); err != nil {
			return err
		}
	}

	return tx.Commit()
}

func NextSortOrder(db *sql.DB) (int, error) {
	var max sql.NullInt64
	if err := db.QueryRow(`SELECT MAX(sort_order) FROM photos`).Scan(&max); err != nil {
		return 0, err
	}
	if !max.Valid {
		return 1, nil
	}
	return int(max.Int64) + 1, nil
}

func scanPhoto(scanner interface{ Scan(dest ...any) error }) (Photo, error) {
	var photo Photo
	var enabled int
	if err := scanner.Scan(
		&photo.ID,
		&photo.Filename,
		&photo.OriginalName,
		&photo.Size,
		&photo.Width,
		&photo.Height,
		&photo.SortOrder,
		&enabled,
		&photo.CreatedAt,
	); err != nil {
		return Photo{}, err
	}
	photo.Enabled = enabled == 1
	photo.URL = "/uploads/" + photo.Filename
	return photo, nil
}

func boolToInt(value bool) int {
	if value {
		return 1
	}
	return 0
}

func IsNotFound(err error) bool {
	return errors.Is(err, sql.ErrNoRows)
}
