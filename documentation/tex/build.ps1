param(
    [string]$Document = 'all',
    [switch]$Clean
)

$ErrorActionPreference = 'Stop'
$texRoot = [System.IO.Path]::GetFullPath($PSScriptRoot)
$documentationRoot = [System.IO.Path]::GetFullPath((Join-Path $texRoot '..'))
$documents = @(
    Get-ChildItem -LiteralPath $texRoot -Recurse -File -Filter '*.tex' |
        Where-Object {
            $relative = $_.FullName.Substring($texRoot.Length) -replace '^[\\/]+', ''
            $relative -notmatch '(^|[\\/])\.agents[\\/]' -and
                [System.IO.File]::ReadAllText($_.FullName).Contains('\begin{document}')
        } |
        Sort-Object FullName
)
if ($documents.Count -eq 0) { throw "No standalone TeX documents found in $texRoot" }

$selected = @($documents)
if ($Document -ne 'all') {
    $requested = ($Document -replace '\\', '/') -replace '^\./', ''
    $selected = @($documents | Where-Object {
        $relative = ($_.FullName.Substring($texRoot.Length) -replace '^[\\/]+', '') -replace '\\', '/'
        $relative -eq $requested -or
            $relative -eq "$requested.tex" -or
            $_.Name -eq $requested -or
            $_.BaseName -eq $requested -or
            $_.Directory.Name -eq $requested
    })
    if ($selected.Count -ne 1) {
        throw "Expected one standalone TeX document for '$Document'; found $($selected.Count). Use a relative .tex path."
    }
}
$generated = @(
    '.pdf', '.aux', '.bbl', '.bcf', '.blg', '.dvi', '.fdb_latexmk',
    '.fls', '.log', '.out', '.ps', '.run.xml', '.synctex.gz', '.toc',
    '.lof', '.lot', '.nav', '.snm', '.xdv', '.idx', '.ilg', '.ind',
    '.glo', '.gls', '.glg', '.acn', '.acr', '.alg', '.ist', '.vrb', '.blx.bib'
)

foreach ($selectedDocument in $selected) {
    $source = $selectedDocument.FullName
    $directory = $selectedDocument.DirectoryName
    $key = ($source.Substring($texRoot.Length) -replace '^[\\/]+', '') -replace '\\', '/'
    $stem = $selectedDocument.BaseName
    $outputDirectoryOption = '-output-directory=' + $documentationRoot

    if ($Clean) {
        $removed = 0
        foreach ($scanDirectory in @($directory, $documentationRoot)) {
            foreach ($file in (Get-ChildItem -LiteralPath $scanDirectory -File)) {
                if (-not $file.Name.StartsWith($stem + '.', [StringComparison]::OrdinalIgnoreCase) -and
                    $file.Name -ne 'texput.log') { continue }
                $isGenerated = $file.Name -eq 'texput.log'
                foreach ($suffix in $generated) {
                    if ($file.Name.EndsWith($suffix, [StringComparison]::OrdinalIgnoreCase)) {
                        $isGenerated = $true
                        break
                    }
                }
                if ($file.Name.StartsWith($stem + '.pxmem-', [StringComparison]::OrdinalIgnoreCase) -and
                    $file.Name.EndsWith('.tex', [StringComparison]::OrdinalIgnoreCase)) {
                    $isGenerated = $true
                }
                if ($isGenerated) {
                    Remove-Item -LiteralPath $file.FullName -Force
                    $removed++
                }
            }
        }
        Write-Output "$key : removed $removed generated files"
        continue
    }

    Push-Location -LiteralPath $directory
    try {
        $name = [System.IO.Path]::GetFileName($source)
        $output = & pdflatex $outputDirectoryOption -halt-on-error -file-line-error -interaction=nonstopmode $name 2>&1
        if ($LASTEXITCODE -ne 0) { throw "pdfLaTeX failed for $key`n$($output | Select-Object -Last 20 | Out-String)" }
        $aux = Join-Path $documentationRoot ($stem + '.aux')
        if ((Test-Path -LiteralPath $aux) -and
            [System.IO.File]::ReadAllText($aux).Contains('\bibdata{')) {
            $sourceAux = Join-Path $directory ($stem + '.aux')
            Copy-Item -LiteralPath $aux -Destination $sourceAux -Force
            try {
                $output = & bibtex $stem 2>&1
                if ($LASTEXITCODE -ne 0) { throw "BibTeX failed for $key`n$($output | Select-Object -Last 20 | Out-String)" }
                foreach ($extension in @('.bbl', '.blg')) {
                    Move-Item -LiteralPath (Join-Path $directory ($stem + $extension)) -Destination $documentationRoot -Force
                }
            }
            finally { Remove-Item -LiteralPath $sourceAux -Force -ErrorAction SilentlyContinue }
        }
        for ($pass = 0; $pass -lt 2; $pass++) {
            $output = & pdflatex $outputDirectoryOption -halt-on-error -file-line-error -interaction=nonstopmode $name 2>&1
            if ($LASTEXITCODE -ne 0) { throw "pdfLaTeX failed for $key`n$($output | Select-Object -Last 20 | Out-String)" }
        }
        $pdf = Join-Path $documentationRoot ($stem + '.pdf')
        if (-not (Test-Path -LiteralPath $pdf)) { throw "Missing PDF: $pdf" }
        Write-Output "$key : $pdf"
    }
    finally {
        Pop-Location
    }
}
