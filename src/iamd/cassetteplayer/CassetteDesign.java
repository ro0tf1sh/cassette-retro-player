package iamd.cassetteplayer;

import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;

import iamd.ui.ScopedAffineTransform;

public enum CassetteDesign
{
    BASIC(new PaintingAlgorithmIfz()
    {
        @Override
        public void paintLabel(Graphics2D g2, AffineTransform tx2, double w,
                double h, CassettePainterDataModel dataModel)
        {
            g2.setColor(dataModel.labelColor);
            g2.fill(tx2.createTransformedShape(new RoundRectangle2D.Double(0, 0, w, h, 32, 32)));
            
            g2.setColor(dataModel.labelColor.darker().darker());
            g2.fill(tx2.createTransformedShape(new RoundRectangle2D.Double(5, 5, w - 10, h - 10, 32, 32)));

            g2.setColor(dataModel.labelColor);
            g2.fill(tx2.createTransformedShape(new Rectangle2D.Double(0, 20, w, 80)));
            
            paintSideAndQuality(g2, tx2, w, h, dataModel);
            
            paintHeaderAndBodyText(g2, tx2, w, dataModel);
        }
    }),
    
    RAINBOW(new PaintingAlgorithmIfz()
    {
        @Override
        public void paintLabel(Graphics2D g2, AffineTransform tx2, double w,
                double h, CassettePainterDataModel dataModel)
        {
            g2.setColor(dataModel.labelColor);
            g2.fill(tx2.createTransformedShape(new RoundRectangle2D.Double(0, 0, w, h, 32, 32)));
            
            g2.setColor(dataModel.labelColor.darker().darker());
            g2.fill(tx2.createTransformedShape(new RoundRectangle2D.Double(5, 5, w - 10, h - 10, 32, 32)));

            double bandSize = 128;
            
            Color[] colors = new Color[] 
            { 
                new Color(234, 83, 112), 
                new Color(238, 122, 81), 
                new Color(239, 234, 110), 
                new Color(37, 128, 67), 
                new Color(32, 139, 202)
            };
            
            for (int i = 0; i < 5; i ++)
            {
                g2.setColor(colors[i]);
                
                g2.fill(tx2.createTransformedShape(new Rectangle2D.Double(
                        5, 120 + 1. * i * bandSize / colors.length, 
                        w - 10, bandSize / colors.length)));
            }
            
            g2.setColor(dataModel.labelColor);
            g2.fill(tx2.createTransformedShape(new Rectangle2D.Double(0, 20, w, 80)));
            
            paintSideAndQuality(g2, tx2, w, h, dataModel);
            
            paintHeaderAndBodyText(g2, tx2, w, dataModel);
        }
    });
    
    interface PaintingAlgorithmIfz
    {
        public void paintLabel(Graphics2D g2, AffineTransform tx2, double w, double h, CassettePainterDataModel dataModel);
    }

    final public PaintingAlgorithmIfz algorithm;
    
    CassetteDesign(PaintingAlgorithmIfz algorithm)
    {
        this.algorithm = algorithm;
    }

    static private void paintHeaderAndBodyText(Graphics2D g2, AffineTransform tx2, double w,
            CassettePainterDataModel dataModel)
    {
        try (ScopedAffineTransform sat = new ScopedAffineTransform(g2))
        {
            g2.transform(tx2);
            g2.translate(w / 2, 0);
            
            int maxStringWidth = (int) (.95 * w);
            
            if (dataModel.bodyText != null)
            {
                g2.setFont(dataModel.bodyTextFont);
                
                FontMetrics fm = g2.getFontMetrics(dataModel.bodyTextFont);
                
                int row = 0;
                
                for (String line : trimStringWidth(maxStringWidth, 2, fm, dataModel.bodyText))
                {
                    g2.drawString(line, (int) - fm.stringWidth(line) / 2, 65 + 25 * row);
                    
                    row ++;
                }
            }
            
            if (dataModel.headerLine != null)
            {
                g2.setFont(dataModel.headerFont);
                
                FontMetrics fm = g2.getFontMetrics(dataModel.headerFont);
                
                String printLine = trimStringWidth(maxStringWidth, 1, fm, dataModel.headerLine).get(0);
                
                if (printLine != null)
                    g2.drawString(printLine, (int) - fm.stringWidth(printLine) / 2, 40);
            }
        }
    }
    
    static private void paintSideAndQuality(Graphics2D g2, AffineTransform tx2,
            double w, double h, CassettePainterDataModel dataModel)
    {
        g2.setColor(dataModel.textColor);
        
        int lateralDecentering = 8;
        
        try (ScopedAffineTransform sat = new ScopedAffineTransform(g2))
        {
            g2.transform(tx2);
            g2.translate((100 - lateralDecentering) * w / 100, 60 * h / 100);
            g2.setFont(dataModel.sideFont);
            
            FontMetrics fm = g2.getFontMetrics(dataModel.sideFont);
            
            g2.drawString(dataModel.side.name(), - fm.stringWidth(dataModel.side.name()) / 2, 0);
        }
        
        try (ScopedAffineTransform sat = new ScopedAffineTransform(g2))
        {
            g2.transform(tx2);
            g2.translate(lateralDecentering * w / 100, 51 * h / 100);
            g2.setFont(dataModel.detailsFont);
            
            FontMetrics fm = g2.getFontMetrics(dataModel.detailsFont);
            
            String[] messages = new String[] { dataModel.qualityStereo, dataModel.qualityBitRate };
            
            int i = 0;
            
            for (String line : messages)
            {
                if (line != null)
                    g2.drawString(line, - fm.stringWidth(line) / 2, 20 * i);
                
                i ++;
            }
        }
    }
    static private ArrayList<String> trimStringWidth(int maxWidth, int numRows, FontMetrics fm, String text)
    {
        String firstLine = text;
        
        if (fm.stringWidth(firstLine) > maxWidth)
        {
            if (numRows <= 1)
            {
                for (int i = firstLine.length() - 1; 
                    canBeBroken(firstLine.charAt(i)) || fm.stringWidth(firstLine.trim() + "...") > maxWidth; i --)
                {
                    firstLine = firstLine.substring(0, i);
                }
                
                firstLine = firstLine.trim() + "...";
            }
            else
            {
                String remainingText = "";
                
                for (int i = firstLine.length() - 1; 
                    canBeBroken(firstLine.charAt(i)) || fm.stringWidth(firstLine.trim()) > maxWidth; 
                    i --)
                {
                    remainingText = firstLine.substring(i) + remainingText;

                    firstLine = firstLine.substring(0, i);
                }
                
                firstLine = firstLine.trim();
                ArrayList<String> restOfLines = trimStringWidth(maxWidth, numRows - 1, fm, remainingText);
                restOfLines.add(0, firstLine);
                return restOfLines;
            }
        }
        
        ArrayList<String> lines = new ArrayList<String>();
        lines.add(firstLine);
        return lines;
    }

    private static boolean canBeBroken(char c)
    {
        return Character.isAlphabetic(c) || c == '\'';
    }
}
