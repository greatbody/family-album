package com.greatbody.familyalbum;

public class PhotoItem {

    private final String filename;
    private final String url;

    public PhotoItem(String filename, String url) {
        this.filename = filename;
        this.url = url;
    }

    public String getFilename() {
        return filename;
    }

    public String getUrl() {
        return url;
    }
}
