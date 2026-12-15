package br.com.psdurco.localradiofun;

import java.io.File;
import java.util.Locale;

/** Uma faixa MP3 da biblioteca. O nome do arquivo e o titulo (musica e cantor). */
public final class Track {
    /** Identificador estavel: "<rootId>/<caminho relativo dentro da raiz>". */
    public final String id;
    public final String rootId;
    /** Caminho relativo dentro da raiz, com '/' (ex.: "Rock/Queen - Bohemian Rhapsody.mp3"). */
    public final String rel;
    /** Nome do arquivo sem a extensao .mp3. */
    public final String title;
    /** Pasta relativa da faixa ("Rock/Queen") ou "" se estiver na raiz. */
    public final String folder;
    /** Ultima pasta da hierarquia (o "genero"), ou o rotulo da raiz. */
    public final String folderName;
    public final String absPath;
    /** content:// do MediaStore (quando a biblioteca veio do MediaStore); senao null. */
    public final String uri;

    public Track(String rootId, String rootLabel, File rootDir, String rel) {
        this(rootId, rootLabel, rootDir, rel, null);
    }

    public Track(String rootId, String rootLabel, File rootDir, String rel, String uri) {
        this.rootId = rootId;
        this.rel = rel;
        this.id = rootId + "/" + rel;
        int slash = rel.lastIndexOf('/');
        String fileName = slash >= 0 ? rel.substring(slash + 1) : rel;
        this.folder = slash >= 0 ? rel.substring(0, slash) : "";
        if (this.folder.isEmpty()) {
            this.folderName = rootLabel;
        } else {
            int s2 = this.folder.lastIndexOf('/');
            this.folderName = s2 >= 0 ? this.folder.substring(s2 + 1) : this.folder;
        }
        String lower = fileName.toLowerCase(Locale.ROOT);
        this.title = lower.endsWith(".mp3") ? fileName.substring(0, fileName.length() - 4) : fileName;
        this.absPath = new File(rootDir, rel).getAbsolutePath();
        this.uri = uri;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Track)) return false;
        return id.equals(((Track) o).id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return id;
    }
}
