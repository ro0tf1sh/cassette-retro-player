package iamd.cassetteplayer.model;

public class CassettePlayerDataModel
{
    public enum Status
    {
        STOP,
        RWND, 
        PLAY, 
        FFWD;
    }
    
    private Status status;

    public Status getStatus()
    {
        return this.status;
    }

    public void setStatus(Status status)
    {
        this.status = status;
    }
}
